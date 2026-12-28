package com.compressly.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import com.compressly.data.MediaReader
import com.compressly.data.MediaStoreWriter
import com.compressly.domain.ClipItem
import com.compressly.domain.TrimRange
import com.compressly.domain.VideoInfo
import com.compressly.engine.EncodeOutcome
import com.compressly.engine.FFmpegEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Turns photos and reversed clips into ordinary video files, so the timeline, the preview and
 * the export need no special cases. The files live with the app and go when no edit uses them.
 */
class ClipMaker(private val context: Context, private val reader: MediaReader) {

    private val writer = MediaStoreWriter(context)
    private val engine = FFmpegEngine()
    private val dir = File(context.filesDir, "made").apply { mkdirs() }

    fun newFile(extension: String) = File(dir, UUID.randomUUID().toString() + extension)

    fun isPhoto(uri: Uri) = context.contentResolver.getType(uri)?.startsWith("image/") == true

    fun clean(used: Set<Uri>) {
        dir.listFiles().orEmpty().filter { Uri.fromFile(it) !in used }.forEach { it.delete() }
    }

    /** A clip that shows the photo for as long as it is stretched, up to [PHOTO_MAX_S] seconds. */
    suspend fun photo(uri: Uri): ClipItem? = withContext(Dispatchers.IO) {
        val picture = runCatching { decode(uri) }.getOrNull() ?: return@withContext null
        still(picture, reader.name(uri), PHOTO_START_MS)
    }

    /** A clip that stands still on [picture]. */
    suspend fun still(picture: Bitmap, name: String, showMs: Long): ClipItem? = withContext(Dispatchers.IO) {
        val file = File(writer.workDir, "photo_${UUID.randomUUID()}.png")
        val out = newFile(".mp4")
        try {
            file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val made = run(
                "-loop", "1", "-framerate", "10", "-t", "$PHOTO_MAX_S", "-i", file.path,
                "-vf", "scale=out_color_matrix=bt709:out_range=tv,format=yuv420p",
                "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709",
                "-c:v", "libx264", "-preset", "ultrafast", "-crf", "16", "-g", "10", out.path,
            )
            val video = if (made) reader.video(Uri.fromFile(out)) else null
            if (video == null) out.delete()
            // Zero bytes marks it as made here: there is no original to compare the export with.
            video?.let { ClipItem(it.copy(displayName = name, sizeBytes = 0L), TrimRange(0L, showMs)) }
        } finally {
            file.delete()
        }
    }

    /** The kept part of [clip], back to front. Works in short pieces to spare the memory. */
    suspend fun reversed(clip: ClipItem): VideoInfo? = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val parts = mutableListOf<File>()
        val out = newFile(".mp4")
        var done = false
        try {
            val source = writer.stageInput(id, clip.video.uri, clip.video.displayName).also { parts += it }
            val fps = reader.frameRate(clip.video.uri).roundToInt().coerceIn(10, 60)
            val small = max(clip.video.width, clip.video.height) <= 1280
            val pieceMs = if (small) 1000L else 500L
            val count = ceil(clip.trim.durationMs / pieceMs.toDouble()).toInt()
            val list = File(writer.workDir, "list_$id.txt").also { parts += it }
            val names = StringBuilder()
            for (i in count - 1 downTo 0) {
                val from = clip.trim.startMs + i * pieceMs
                val length = min(pieceMs, clip.trim.endMs - from)
                val frames = (length * fps / 1000).toInt()
                if (frames < 1) continue
                val piece = File(writer.workDir, "rev_${id}_$i.mp4").also { parts += it }
                val made = run(
                    "-ss", sec(from), "-t", sec(length), "-i", source.path,
                    "-vf", "scale='if(gt(iw,ih),min(1920,iw),-2)':'if(gt(iw,ih),-2,min(1920,ih))'," +
                        "fps=$fps,trim=end_frame=$frames,reverse,format=yuv420p",
                    "-an", "-c:v", "libx264", "-preset", "ultrafast", "-crf", "17", "-g", "$fps",
                    "-video_track_timescale", "90000", piece.path,
                )
                if (!made) return@withContext null
                names.append("file '").append(piece.path).append("'\n")
            }
            list.writeText(names.toString())

            val joined = mutableListOf("-f", "concat", "-safe", "0", "-i", list.path)
            if (clip.video.hasAudio) {
                val sound = File(writer.workDir, "rev_$id.m4a").also { parts += it }
                val made = run(
                    "-ss", sec(clip.trim.startMs), "-t", sec(clip.trim.durationMs), "-i", source.path,
                    "-vn", "-af", "areverse", "-c:a", "aac", "-b:a", "192k", sound.path,
                )
                if (!made) return@withContext null
                joined += listOf("-i", sound.path, "-map", "0:v:0", "-map", "1:a:0")
            }
            joined += listOf("-c", "copy", "-movflags", "+faststart", out.path)
            if (!run(*joined.toTypedArray())) return@withContext null
            reader.video(Uri.fromFile(out))?.copy(displayName = clip.video.displayName)?.also { done = true }
        } finally {
            parts.forEach { it.delete() }
            if (!done) out.delete()
        }
    }

    private suspend fun run(vararg args: String): Boolean =
        engine.encode(arrayOf("-hide_banner", "-nostdin", "-loglevel", "error", "-y", *args), 0L) {} is EncodeOutcome.Success

    /** Upright, with even sides no longer than 1920. */
    private fun decode(uri: Uri): Bitmap {
        val full = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val scale = min(1f, MAX_SIDE / max(info.size.width, info.size.height))
                d.setTargetSize(
                    max(2, (info.size.width * scale).roundToInt()),
                    max(2, (info.size.height * scale).roundToInt()),
                )
            }
        } else {
            context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it) }
        }
        val scale = min(1f, MAX_SIDE / max(full.width, full.height))
        fun even(v: Int) = max(2, (v * scale / 2).roundToInt() * 2)
        return Bitmap.createScaledBitmap(full, even(full.width), even(full.height), true)
    }

    private fun sec(ms: Long) = String.format(Locale.ROOT, "%.3f", ms / 1000.0)

    companion object {
        const val MAX_REVERSE_MS = 60_000L
        private const val PHOTO_MAX_S = 30
        private const val PHOTO_START_MS = 4_000L
        private const val MAX_SIDE = 1920f
    }
}
