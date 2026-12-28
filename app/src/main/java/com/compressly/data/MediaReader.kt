package com.compressly.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.compressly.domain.VideoInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads files the user hands over directly: from the photo picker, a file picker or a share. */
class MediaReader(private val context: Context) {

    data class Sound(val uri: Uri, val name: String, val durationMs: Long)

    /** Null when the file is not a video this phone can read. Sizes are as displayed. */
    suspend fun video(uri: Uri): VideoInfo? = withContext(Dispatchers.IO) {
        keepAccess(uri)
        read(uri) { meta ->
            val width = meta.int(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            val height = meta.int(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            val duration = meta.long(MediaMetadataRetriever.METADATA_KEY_DURATION)
            if (width <= 0 || height <= 0 || duration <= 0) return@read null
            val sideways = meta.int(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0
            val (name, size) = nameAndSize(uri)
            VideoInfo(
                uri = uri,
                displayName = name,
                durationMs = duration,
                sizeBytes = size,
                width = if (sideways) height else width,
                height = if (sideways) width else height,
                hasAudio = meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes",
                dateAddedSeconds = 0L,
            )
        }
    }

    /** Works for audio files and for videos that have a sound track. */
    suspend fun sound(uri: Uri): Sound? = withContext(Dispatchers.IO) {
        keepAccess(uri)
        read(uri) { meta ->
            val duration = meta.long(MediaMetadataRetriever.METADATA_KEY_DURATION)
            val hasAudio = meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            if (!hasAudio || duration <= 0) null else Sound(uri, nameAndSize(uri).first, duration)
        }
    }

    suspend fun frameRate(uri: Uri): Double = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            (0 until extractor.trackCount).map { extractor.getTrackFormat(it) }
                .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                ?.takeIf { it.containsKey(MediaFormat.KEY_FRAME_RATE) }
                ?.getInteger(MediaFormat.KEY_FRAME_RATE)?.toDouble()
                ?.takeIf { it in 5.0..240.0 }?.coerceAtMost(60.0) ?: 30.0
        } catch (t: Throwable) {
            30.0
        } finally {
            extractor.release()
        }
    }

    /** Saves one full-size frame to Pictures/Compressly. */
    suspend fun saveFrame(uri: Uri, timeMs: Long, name: String): Boolean = withContext(Dispatchers.IO) {
        val frame = read(uri) {
            it.getFrameAtTime(timeMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST)
        } ?: return@withContext false
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/" + VideoLibrary.ALBUM,
                )
            }
        }
        runCatching {
            val target = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext false
            val written = runCatching {
                resolver.openOutputStream(target)?.use { frame.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            }.getOrNull() == true
            if (!written) resolver.delete(target, null, null)
            written
        }.getOrDefault(false)
    }

    /** One frame, no larger than [maxSide] unless that is 0. [exact] costs more but is not just a nearby keyframe. */
    suspend fun still(uri: Uri, timeMs: Long, maxSide: Int, exact: Boolean): Bitmap? = withContext(Dispatchers.IO) {
        val option = if (exact) MediaMetadataRetriever.OPTION_CLOSEST else MediaMetadataRetriever.OPTION_CLOSEST_SYNC
        read(uri) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && maxSide > 0) {
                it.getScaledFrameAtTime(timeMs * 1000, option, maxSide, maxSide)
            } else {
                it.getFrameAtTime(timeMs * 1000, option)
            }
        }
    }

    fun name(uri: Uri): String = nameAndSize(uri).first

    /** Lets a saved draft open the file again later. Not every source allows it. */
    private fun keepAccess(uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun nameAndSize(uri: Uri): Pair<String, Long> {
        var name: String? = null
        var size = 0L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null, null, null,
            )?.use { row ->
                if (row.moveToFirst()) {
                    name = row.getString(0)
                    size = if (row.isNull(1)) 0L else row.getLong(1)
                }
            }
        }
        if (size <= 0L) {
            size = runCatching {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
            }.getOrNull() ?: 0L
        }
        return (name ?: uri.lastPathSegment ?: "video.mp4") to size.coerceAtLeast(0L)
    }

    private inline fun <T> read(uri: Uri, block: (MediaMetadataRetriever) -> T?): T? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            block(retriever)
        } catch (t: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun MediaMetadataRetriever.int(key: Int) = extractMetadata(key)?.toIntOrNull() ?: 0
    private fun MediaMetadataRetriever.long(key: Int) = extractMetadata(key)?.toLongOrNull() ?: 0L
}
