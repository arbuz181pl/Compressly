package com.compressly.engine

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.compressly.domain.EncoderSettings
import com.compressly.domain.SizeEstimator
import com.compressly.domain.TrimRange
import com.compressly.domain.VideoCodec
import com.compressly.domain.VideoInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

private const val TAG = "Compressly/Chip"
private const val PROGRESS_EVERY_MS = 250L

/**
 * Shrinks a single video with the phone's own video chip, through Media3 Transformer. The pictures stay
 * on the graphics chip all the way, which makes large videos many times faster than on the processor.
 *
 * FFmpeg can drive the same encoder, but hands it pictures from memory, and that crashed the codec
 * service of a Galaxy S26 Ultra. So FFmpeg only ever uses its own encoders here.
 */
@OptIn(UnstableApi::class)
class ChipEngine(private val context: Context) {

    private val main = Handler(Looper.getMainLooper())
    @Volatile
    private var stop: (() -> Unit)? = null

    suspend fun encode(
        video: VideoInfo,
        trim: TrimRange,
        settings: EncoderSettings,
        fps: Double,
        output: File,
        onProgress: (EncodeProgress) -> Unit,
    ): EncodeOutcome = withContext(Dispatchers.Main) {
        val started = SystemClock.elapsedRealtime()
        val outcome = suspendCancellableCoroutine<EncodeOutcome> { cont ->
            var watch: Runnable? = null
            fun finish(outcome: EncodeOutcome) {
                watch?.let(main::removeCallbacks)
                stop = null
                if (cont.isActive) cont.resume(outcome)
            }

            val transformer = Transformer.Builder(context)
                .setVideoMimeType(if (settings.codec == VideoCodec.HEVC) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setEncoderFactory(
                    DefaultEncoderFactory.Builder(context)
                        .setRequestedVideoEncoderSettings(
                            VideoEncoderSettings.Builder().setBitrate(kbps(video, settings, fps) * 1000).build(),
                        )
                        .build(),
                )
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, result: ExportResult) = finish(EncodeOutcome.Success)

                    override fun onError(composition: Composition, result: ExportResult, error: ExportException) =
                        finish(EncodeOutcome.Failure(error.message ?: error.errorCodeName, error.stackTraceToString()))
                })
                .build()

            val poll = object : Runnable {
                private val holder = ProgressHolder()
                override fun run() {
                    if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                        val fraction = holder.progress / 100f
                        val spent = (SystemClock.elapsedRealtime() - started).coerceAtLeast(1L)
                        val left = if (fraction > 0.02f) (spent * (1 - fraction) / fraction / 1000).toLong() else null
                        onProgress(EncodeProgress(fraction, fraction * trim.durationMs / spent.toDouble(), left))
                    }
                    main.postDelayed(this, PROGRESS_EVERY_MS)
                }
            }
            watch = poll
            stop = {
                transformer.cancel()
                finish(EncodeOutcome.Cancelled)
            }
            cont.invokeOnCancellation { main.post { transformer.cancel(); main.removeCallbacks(poll) } }

            runCatching { transformer.start(composition(video, trim, settings), output.absolutePath) }
                .onSuccess { main.postDelayed(poll, PROGRESS_EVERY_MS) }
                .onFailure { finish(EncodeOutcome.Failure(it.toString(), it.stackTraceToString())) }
        }
        Log.i(TAG, "${trim.durationMs} ms of video in ${SystemClock.elapsedRealtime() - started} ms: ${outcome::class.simpleName}")
        outcome
    }

    /** Safe to call from any thread, also when nothing runs. */
    fun cancel() {
        main.post { stop?.invoke() }
    }

    private fun kbps(video: VideoInfo, settings: EncoderSettings, fps: Double): Int {
        settings.videoBitrateKbps?.takeIf { settings.targetBytes != null }?.let { return it }
        val (w, h) = SizeEstimator.targetSize(video, settings)
        return SizeEstimator.chipKbps(w, h, minOf(fps, settings.fpsCap?.toDouble() ?: fps), settings.crf, settings.codec)
    }

    private fun composition(video: VideoInfo, trim: TrimRange, settings: EncoderSettings): Composition {
        val source = MediaItem.Builder().setUri(video.uri).setClippingConfiguration(
            MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(trim.startMs)
                .setEndPositionMs(trim.endMs)
                .build(),
        ).build()
        val effects = buildList<Effect> {
            settings.fpsCap?.let { add(FrameDropEffect.createDefaultFrameDropEffect(it.toFloat())) }
            // Only shrink; scaling up would spend bytes for no visible gain.
            settings.resolution.maxHeight?.takeIf { it < video.shortSide }?.let { add(Presentation.createForShortSide(it)) }
        }
        val item = EditedMediaItem.Builder(source)
            .setRemoveAudio(!settings.keepAudio)
            .setEffects(Effects(emptyList(), effects))
            .build()
        return Composition.Builder(EditedMediaItemSequence.Builder(item).build())
            // Bright HDR videos would look washed out in a normal file.
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
    }
}
