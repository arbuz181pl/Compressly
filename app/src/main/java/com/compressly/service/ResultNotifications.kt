package com.compressly.service

import android.Manifest
import android.app.ActivityManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.util.Size
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.compressly.MainActivity
import com.compressly.R
import com.compressly.core.Format
import com.compressly.domain.CompressJob
import com.compressly.domain.CompressResult
import com.compressly.domain.JobError
import kotlin.math.roundToInt

/** One notification per finished video: saved, or what went wrong and what to do about it. */
object ResultNotifications {

    private const val SAVED = "saved"
    private const val PROBLEMS = "problems"
    private const val ID = 4712

    fun createChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        fun add(id: String, @StringRes name: Int, @StringRes text: Int, vararg buzz: Long) = manager.createNotificationChannel(
            NotificationChannel(id, context.getString(name), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = context.getString(text)
                vibrationPattern = buzz
            },
        )
        // A light "ta, ta-dam" for good news, three fading pulses for a problem.
        add(SAVED, R.string.results_channel, R.string.results_channel_text, 0, 35, 120, 35, 60, 90)
        add(PROBLEMS, R.string.problems_channel, R.string.problems_channel_text, 0, 180, 100, 120, 100, 80)
    }

    fun saved(context: Context, job: CompressJob, result: CompressResult) {
        val done = job.copy(result = result)
        val text = buildString {
            append(Format.bytes(result.sizeBytes))
            val percent = (done.savedFraction * 100).roundToInt()
            if (percent > 0) append("  \u00B7  " + context.getString(R.string.percent_smaller, percent))
        }
        val code = job.id.hashCode()
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(result.uri, job.kind.mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val send = Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType(job.kind.mime).putExtra(Intent.EXTRA_STREAM, result.uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            null,
        )
        post(
            context, job.id,
            base(context, SAVED, job.id)
                .setContentTitle(context.getString(R.string.saved_as_name, result.displayName))
                .setContentText(text)
                .setLargeIcon(picture(context, result.uri))
                .addAction(0, context.getString(R.string.open), activity(context, code + 1, view))
                .addAction(0, context.getString(R.string.share), activity(context, code + 2, send)),
        )
    }

    fun failed(context: Context, job: CompressJob, message: String) = post(
        context, job.id,
        base(context, PROBLEMS, job.id)
            .setContentTitle(context.getString(R.string.not_saved, job.outputName))
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setCategory(NotificationCompat.CATEGORY_ERROR),
    )

    fun remove(context: Context, jobId: String) {
        context.getSystemService(NotificationManager::class.java)?.cancel(jobId, ID)
    }

    @StringRes
    fun message(error: JobError): Int = when (error) {
        JobError.SPACE -> R.string.err_space
        JobError.MISSING -> R.string.err_missing
        JobError.DAMAGED -> R.string.err_damaged
        JobError.PERMISSION -> R.string.err_permission
        JobError.CODEC -> R.string.err_codec
        JobError.DECODER -> R.string.err_decoder
        JobError.TOO_LONG -> R.string.err_too_long
        JobError.OTHER -> R.string.err_generic
    }

    private fun base(context: Context, channel: String, jobId: String) = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_stat_compress)
        .setColor(ContextCompat.getColor(context, R.color.brand_coral))
        .setAutoCancel(true)
        // With the app open its own message is enough, so the phone stays quiet.
        .setSilent(appIsOpen())
        .setContentIntent(
            activity(
                context,
                jobId.hashCode(),
                Intent(context, MainActivity::class.java)
                    .setAction(MainActivity.ACTION_SHOW_QUEUE)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            ),
        )

    private fun activity(context: Context, code: Int, intent: Intent) = PendingIntent.getActivity(
        context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun post(context: Context, jobId: String, builder: NotificationCompat.Builder) {
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (allowed) context.getSystemService(NotificationManager::class.java)?.notify(jobId, ID, builder.build())
    }

    private fun picture(context: Context, uri: Uri): Bitmap? =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) null
        else runCatching { context.contentResolver.loadThumbnail(uri, Size(256, 256), null) }.getOrNull()

    private fun appIsOpen(): Boolean {
        val me = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(me)
        return me.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }
}
