package com.compressly.service

import com.compressly.domain.SizeEstimator
import com.compressly.domain.CompressJob
import com.compressly.domain.JobError
import com.compressly.R
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ServiceCompat
import com.compressly.data.JobRepository
import com.compressly.data.MediaStoreWriter
import com.compressly.data.VideoProbe
import com.compressly.domain.CompressResult
import com.compressly.domain.JobStatus
import com.compressly.domain.SizeFit
import com.compressly.domain.SpeedPreset
import com.compressly.engine.ChipEngine
import com.compressly.engine.EncodeOutcome
import com.compressly.engine.EncodeProgress
import com.compressly.engine.FFmpegArgs
import com.compressly.engine.FFmpegEngine
import com.compressly.engine.ProjectArgs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import java.io.File

private const val TAG = "Compressly/Service"

/** Encodes allowed for a size-limited job before giving up on fitting it. */
private const val MAX_FIT_ATTEMPTS = 3

private const val MAX_AWAKE_MS = 6L * 60 * 60 * 1000

private const val FULL_DISK_BYTES = 20L * 1024 * 1024

/**
 * Runs the batch queue as a foreground service so compression survives the app being
 * backgrounded, and drives the progress notification.
 *
 * Jobs run one at a time: parallel x264 encodes on a phone fight over the same CPU cores and
 * finish slower overall, and the progress display only tracks one item meaningfully.
 */
class CompressionService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val engine = FFmpegEngine()
    private val chip by lazy { ChipEngine(applicationContext) }
    private lateinit var writer: MediaStoreWriter
    private lateinit var probe: VideoProbe

    private var drainJob: Job? = null
    private var watchJob: Job? = null

    /** Keeps the processor awake. Without it the work stops as soon as the screen goes dark. */
    private val awake by lazy {
        getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Compressly:saving")
            .apply { setReferenceCounted(false) }
    }
    private var currentJobId: String? = null

    /** Notification updates are throttled to whole percents; FFmpeg reports far more often. */
    private var lastNotifiedPercent = -1

    override fun onCreate() {
        super.onCreate()
        writer = MediaStoreWriter(applicationContext)
        probe = VideoProbe(applicationContext)
        CompressionNotifications.createChannel(this)
        ResultNotifications.createChannel(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING is a compile-time constant, so it is safe to
    // reference from API 29 even though the named field was only documented from API 35.
    @SuppressLint("InlinedApi")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL_CURRENT -> cancelCurrent()
            ACTION_CANCEL_ALL -> cancelAll()
        }

        // Promote to foreground immediately; Android allows a short grace period here.
        //
        // ServiceCompat.startForeground is deliberately avoided: as of androidx.core 1.19.1 it
        // masks the requested type with 0x40000FFF, which does not include
        // FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING (0x2000). That silently reduces the type to
        // "none" and the system throws InvalidForegroundServiceTypeException on API 35+.
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                CompressionNotifications.NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING,
            )
        } else {
            startForeground(CompressionNotifications.NOTIFICATION_ID, notification)
        }

        startObserving()
        return START_NOT_STICKY
    }

    /** Android allows this kind of work six hours a day, and stops an app that goes on regardless. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        JobRepository.jobs.value.filter { !it.status.isTerminal }.forEach { fail(it.id, JobError.OTHER) }
        stopEncoding()
        stopSelf()
    }

    override fun onDestroy() {
        if (awake.isHeld) awake.release()
        drainJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    /**
     * Observes the queue only to refresh the notification and to make sure a drain is
     * running. The drain itself lives in its own coroutine, otherwise collecting here would
     * cancel the loop on every progress tick.
     */
    private fun startObserving() {
        if (watchJob?.isActive == true) return
        watchJob = scope.launch {
            JobRepository.jobs.collect {
                notifyCurrent()
                val hasWork = JobRepository.hasWork()
                if (hasWork && drainJob?.isActive != true) {
                    drainJob = scope.launch { drainQueue() }
                } else if (!hasWork) {
                    ServiceCompat.stopForeground(
                        this@CompressionService,
                        ServiceCompat.STOP_FOREGROUND_REMOVE,
                    )
                    stopSelf()
                }
            }
        }
    }

    private suspend fun drainQueue() {
        while (currentJobId == null) {
            val job = JobRepository.nextQueued() ?: return
            currentJobId = job.id
            // Renewed for every video; the limit is only there in case something goes very wrong.
            awake.acquire(MAX_AWAKE_MS)
            try {
                runJob(job.id)
            } catch (t: Throwable) {
                Log.e(TAG, "Job ${job.id} crashed", t)
                fail(job.id, JobError.from(t.toString()))
            } finally {
                currentJobId = null
            }
        }
    }

    private suspend fun runJob(jobId: String) {
        val job = JobRepository.jobs.value.firstOrNull { it.id == jobId } ?: return

        if (job.settings.cannotFit) {
            fail(jobId, JobError.TOO_LONG)
            return
        }
        // Say so now instead of after minutes of work.
        val room = JobError.bytesNeeded(if (job.project == null) job.video.sizeBytes else 0L, expectedBytes(job))
        if (writer.workDir.usableSpace < room) {
            fail(jobId, JobError.SPACE)
            return
        }

        JobRepository.markRunning(jobId)

        val staged = mutableListOf<File>()
        var encoded: File? = null

        try {
            // 1. Stage the source so FFmpeg can seek it accurately.
            val project = job.project
            val plan = if (project != null) {
                ProjectStager(this, writer).stage(jobId, project, job.settings) { staged += it }
            } else {
                null
            }
            // The video chip reads the original, so only FFmpeg needs a copy.
            var single: File? = null

            // 2. Encode to a private temp file. The MediaStore entry is only created once
            //    the encode succeeds, so a failure never leaves a broken row behind.
            encoded = writer.tempOutput(jobId, job.kind)
            val started = System.currentTimeMillis()
            val fps = if (project == null) probe.probe(job.video.uri).frameRate else job.projectFps
            val chipSuits = job.usesChip(fps)
            var settings = job.settings
            var attempt = 1
            var outcome: EncodeOutcome
            while (true) {
                val onProgress = { progress: EncodeProgress ->
                    JobRepository.markProgress(jobId, progress.fraction, progress.speed, progress.etaSeconds)
                }
                val byChip = chipSuits && settings.usesChip
                if (!byChip && plan == null && single == null) {
                    single = writer.stageInput(jobId, job.video.uri, job.video.displayName).also { staged += it }
                }
                val args = if (byChip) null else if (plan != null && project != null) {
                    ProjectArgs.build(
                        clips = plan.clips,
                        sounds = plan.sounds,
                        overlays = plan.overlays,
                        width = plan.width,
                        height = plan.height,
                        fps = job.projectFps,
                        backdrop = project.backdrop,
                        adjust = project.adjust,
                        fadeIn = project.fadeIn,
                        fadeOut = project.fadeOut,
                        settings = settings,
                        outputPath = encoded.absolutePath,
                        kind = job.kind,
                        layers = plan.layers,
                        vignette = project.vignette,
                        duck = project.duck,
                    )
                } else {
                    FFmpegArgs.build(
                        inputPath = checkNotNull(single).absolutePath,
                        outputPath = encoded.absolutePath,
                        video = job.video,
                        trim = job.trim,
                        settings = settings,
                        kind = job.kind,
                    )
                }
                outcome = if (args == null) {
                    chip.encode(job.video, job.trim, settings, fps, encoded, onProgress)
                } else {
                    engine.encode(args, job.trim.durationMs, onProgress)
                }

                // Not every phone's video encoder takes every size, so the processor does it then.
                if (outcome is EncodeOutcome.Failure && byChip && writer.workDir.usableSpace > FULL_DISK_BYTES) {
                    Log.w(TAG, "The phone's encoder failed, using the processor: ${outcome.log.take(500)}")
                    settings = settings.copy(speed = SpeedPreset.VERYFAST)
                    continue
                }

                // Bitrate targets can drift, so check the real size and go lower if needed.
                val limit = settings.targetBytes ?: break
                val bitrate = settings.videoBitrateKbps ?: break
                if (outcome !is EncodeOutcome.Success || encoded.length() <= limit) break
                if (attempt == MAX_FIT_ATTEMPTS) {
                    fail(jobId, JobError.TOO_LONG)
                    return
                }
                attempt++
                settings = settings.copy(
                    videoBitrateKbps = SizeFit.retryKbps(bitrate, encoded.length(), limit),
                    // The last try goes to the encoder that keeps to its bitrate best.
                    speed = if (attempt == MAX_FIT_ATTEMPTS && byChip) SpeedPreset.VERYFAST else settings.speed,
                )
            }

            when (outcome) {
                is EncodeOutcome.Cancelled -> {
                    JobRepository.markCancelled(jobId)
                    return
                }
                is EncodeOutcome.Failure -> {
                    Log.e(TAG, "ffmpeg failed for ${job.video.displayName}:\n${outcome.log.take(2000)}")
                    fail(jobId, reason(outcome.message + "\n" + outcome.log))
                    return
                }
                is EncodeOutcome.Success -> Unit
            }

            // 3. Read the real size before the temp file is cleaned up.
            val outputBytes = encoded.length().takeIf { it > 0 } ?: 0L
            val displayName = job.outputName
            val outputUri = writer.publish(encoded, displayName, job.kind)
            val (outW, outH) = probe.dimensions(outputUri)
                ?: (job.video.width to job.video.height)

            val result = CompressResult(
                uri = outputUri,
                displayName = displayName,
                sizeBytes = outputBytes,
                durationMs = job.trim.durationMs,
                width = outW,
                height = outH,
                elapsedMs = System.currentTimeMillis() - started,
            )
            // Told first: once the last job is done the service stops itself.
            ResultNotifications.saved(this, job, result)
            JobRepository.markCompleted(jobId, result)
        } catch (t: Throwable) {
            Log.e(TAG, "Job $jobId failed", t)
            fail(jobId, reason(t.toString()))
        } finally {
            staged.forEach { writer.discard(it) }
            encoded?.let { writer.discard(it) }
        }
    }

    private fun expectedBytes(job: CompressJob): Long = when {
        job.kind.isSound -> SizeEstimator.soundBytes(job.kind, job.settings, job.trim.durationMs)
        job.project == null -> SizeEstimator.estimateBytes(job.video, job.trim, job.settings)
        else -> SizeEstimator.estimateBytesFor(
            width = job.video.width,
            height = job.video.height,
            sourceFps = job.projectFps,
            fpsCap = job.settings.fpsCap,
            crf = job.settings.crf,
            codec = job.settings.codec,
            audioBitrateKbps = job.settings.audioBitrateKbps,
            seconds = job.trim.durationMs / 1000.0,
        )
    }

    /** Marks the job failed and tells the person, in the app and as a notification. */
    private fun fail(jobId: String, error: JobError) {
        val job = JobRepository.jobs.value.firstOrNull { it.id == jobId } ?: return
        if (job.status == JobStatus.CANCELLED) return
        val message = getString(ResultNotifications.message(error))
        ResultNotifications.failed(this, job, message)
        JobRepository.markFailed(jobId, message)
    }

    /** FFmpeg does not always name a full disk, so an unclear failure is checked against it. */
    private fun reason(raw: String): JobError {
        val error = JobError.from(raw)
        return if (error == JobError.OTHER && writer.workDir.usableSpace < FULL_DISK_BYTES) JobError.SPACE else error
    }

    private fun stopEncoding() {
        chip.cancel()
        engine.cancelActive()
    }

    private fun cancelCurrent() {
        val id = currentJobId ?: return
        JobRepository.markCancelled(id)
        stopEncoding()
    }

    private fun cancelAll() {
        JobRepository.jobs.value
            .filter { it.status == JobStatus.QUEUED }
            .forEach { JobRepository.markCancelled(it.id) }
        currentJobId?.let {
            JobRepository.markCancelled(it)
            stopEncoding()
        }
    }

    private fun notifyCurrent() {
        val jobs = JobRepository.jobs.value
        val running = jobs.firstOrNull { it.status == JobStatus.RUNNING }
        val percent = ((running?.progress ?: 0f) * 100).toInt()

        // Always refresh on a status change; otherwise only when the rounded percent moves.
        val statusChanged = running?.id != lastRunningId
        lastRunningId = running?.id
        if (!statusChanged && percent == lastNotifiedPercent) return
        lastNotifiedPercent = percent

        getSystemService(NotificationManager::class.java)
            ?.notify(CompressionNotifications.NOTIFICATION_ID, buildNotification())
    }

    private var lastRunningId: String? = null

    private fun buildNotification() = CompressionNotifications.build(
        context = this,
        running = JobRepository.jobs.value.count { it.status == JobStatus.RUNNING },
        queued = JobRepository.jobs.value.count { it.status == JobStatus.QUEUED },
        currentName = JobRepository.jobs.value.firstOrNull { it.status == JobStatus.RUNNING }?.video?.shortName,
        fraction = JobRepository.jobs.value.firstOrNull { it.status == JobStatus.RUNNING }?.progress ?: 0f,
        etaSeconds = JobRepository.jobs.value.firstOrNull { it.status == JobStatus.RUNNING }?.etaSeconds,
        done = JobRepository.jobs.value.count { it.status == JobStatus.COMPLETED },
        savedBytes = JobRepository.totalSavedBytes(),
    )

    companion object {
        const val ACTION_CANCEL_CURRENT = "com.compressly.action.CANCEL_CURRENT"
        const val ACTION_CANCEL_ALL = "com.compressly.action.CANCEL_ALL"

        fun start(context: Context) {
            // minSdk is 26, so startForegroundService is always the correct call.
            context.startForegroundService(Intent(context, CompressionService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, CompressionService::class.java))
        }
    }
}
