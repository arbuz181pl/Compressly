package com.compressly.engine

import com.compressly.domain.ExportKind
import com.compressly.domain.EncoderSettings
import com.compressly.domain.SizeEstimator
import com.compressly.domain.TrimRange
import com.compressly.domain.VideoCodec
import com.compressly.domain.VideoInfo
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Builds the FFmpeg argument vector for a compression job.
 *
 * Arguments are passed to ffmpeg-kit as a `String[]` rather than a shell string, so paths
 * containing spaces, quotes or non-ASCII characters are safe without any escaping.
 */
object FFmpegArgs {

    fun build(
        inputPath: String,
        outputPath: String,
        video: VideoInfo,
        trim: TrimRange,
        settings: EncoderSettings,
        kind: ExportKind = ExportKind.MP4,
    ): Array<String> {
        val args = mutableListOf<String>()

        args += listOf("-hide_banner", "-nostdin", "-loglevel", "error", "-y")

        // Accurate seeking: -ss before -i makes ffmpeg decode-and-discard up to the seek
        // point, which is both fast and frame accurate when re-encoding.
        val startSeconds = trim.startMs / 1000.0
        if (startSeconds > 0.0) {
            args += listOf("-ss", seconds(startSeconds))
        }

        args += listOf("-i", inputPath)

        val lengthSeconds = trim.durationMs / 1000.0
        if (lengthSeconds > 0.0) {
            args += listOf("-t", seconds(lengthSeconds))
        }

        // Map explicitly so subtitle/data tracks never leak into the output.
        if (kind.isVideo) args += listOf("-map", "0:v:0")
        if ((settings.keepAudio || kind.isSound) && video.hasAudio) {
            args += listOf("-map", "0:a:0?")
        }

        val filters = buildFilterChain(video, settings)
        if (kind.isVideo && filters.isNotEmpty()) {
            args += listOf("-vf", filters)
        }

        if (kind.isVideo) {
            val (w, h) = SizeEstimator.targetSize(video, settings)
            args += videoCodecArgs(settings, kind, Frame(w, h, settings.fpsCap?.toDouble() ?: DEFAULT_FPS))
        }
        args += audioArgs(settings.copy(keepAudio = settings.keepAudio || kind.isSound), video.hasAudio, kind)

        // Rewind metadata so the player can start rendering before the whole file is read,
        // and drop any residual rotation side data (the pixels are already upright).
        if (kind.isVideo) args += listOf("-metadata:s:v:0", "rotate=0")
        args += containerArgs(kind)

        args += outputPath
        return args.toTypedArray()
    }

    /** Only the MP4 family has an index that can be moved to the front. */
    internal fun containerArgs(kind: ExportKind): List<String> = when (kind) {
        ExportKind.MP4, ExportKind.MOV, ExportKind.M4A -> listOf("-movflags", "+faststart")
        else -> emptyList()
    }

    /** WebM only takes VP9 here, so it overrides the chosen codec. */
    private fun vp9Args(settings: EncoderSettings): List<String> = buildList {
        addAll(listOf("-c:v", "libvpx-vp9", "-deadline", "realtime", "-cpu-used", "6", "-row-mt", "1"))
        val bitrate = settings.videoBitrateKbps
        if (settings.targetBytes != null && bitrate != null) {
            addAll(listOf("-b:v", "${bitrate}k", "-maxrate", "${bitrate * 3 / 2}k", "-bufsize", "${bitrate * 2}k"))
        } else {
            // VP9 counts quality on a longer scale than H.264.
            addAll(listOf("-b:v", "0", "-crf", (settings.crf + 8).toString()))
        }
        addAll(listOf("-pix_fmt", "yuv420p"))
        settings.fpsCap?.let { addAll(listOf("-r", it.toString())) }
    }

    /** What the encoder will be given; the phone's own encoder works from a bitrate that depends on it. */
    internal data class Frame(val width: Int, val height: Int, val fps: Double)

    private const val DEFAULT_FPS = 30.0

    /** The phone's own video encoder, many times faster than its processor. */
    private fun chipArgs(settings: EncoderSettings, kind: ExportKind, frame: Frame): List<String> = buildList {
        val hevc = settings.codec == VideoCodec.HEVC
        val kbps = settings.videoBitrateKbps?.takeIf { settings.targetBytes != null }
            ?: SizeEstimator.chipKbps(frame.width, frame.height, frame.fps, settings.crf, settings.codec)
        addAll(listOf("-c:v", if (hevc) "hevc_mediacodec" else "h264_mediacodec", "-bitrate_mode", "vbr", "-b:v", "${kbps}k"))
        // A key frame every two seconds keeps seeking quick.
        addAll(listOf("-g", (frame.fps * 2).roundToInt().coerceAtLeast(1).toString()))
        if (hevc && kind != ExportKind.MKV) addAll(listOf("-tag:v", "hvc1"))
        addAll(listOf("-pix_fmt", "nv12"))
        settings.fpsCap?.let { addAll(listOf("-r", it.toString())) }
    }

    internal fun videoCodecArgs(
        settings: EncoderSettings,
        kind: ExportKind = ExportKind.MP4,
        frame: Frame? = null,
    ): List<String> = buildList {
        if (kind == ExportKind.WEBM) {
            addAll(vp9Args(settings))
            return@buildList
        }
        if (settings.usesChip && frame != null) {
            addAll(chipArgs(settings, kind, frame))
            return@buildList
        }
        when (settings.codec) {
            VideoCodec.H264 -> {
                add("-c:v")
                add("libx264")
                add("-preset")
                add(settings.speed.ffmpegName)
                val bitrate = settings.videoBitrateKbps
                if (settings.targetBytes != null && bitrate != null) {
                    add("-b:v")
                    add("${bitrate}k")
                    add("-maxrate")
                    add("${bitrate * 3 / 2}k")
                    add("-bufsize")
                    add("${bitrate * 2}k")
                } else {
                    add("-crf")
                    add(settings.crf.toString())
                }
                add("-profile:v")
                add("high")
                // 4.1 covers 1080p30 and is the safest level for broad device playback.
                add("-level")
                add("4.1")
            }
            VideoCodec.HEVC -> {
                add("-c:v")
                add("libx265")
                add("-preset")
                add(settings.speed.ffmpegName)
                add("-crf")
                add(settings.crf.toString())
                // hvc1 makes HEVC playable in more players than the hev1 default.
                if (kind != ExportKind.MKV) addAll(listOf("-tag:v", "hvc1"))
                add("-x265-params")
                add("log-level=error")
            }
            VideoCodec.MPEG4 -> {
                add("-c:v")
                add("mpeg4")
                add("-q:v")
                add(settings.crf.toString())
            }
        }

        add("-pix_fmt")
        add("yuv420p")

        settings.fpsCap?.let {
            add("-r")
            add(it.toString())
        }
    }

    internal fun audioArgs(
        settings: EncoderSettings,
        hasAudio: Boolean,
        kind: ExportKind = ExportKind.MP4,
    ): List<String> {
        if (!settings.keepAudio || !hasAudio) return listOf("-an")
        val codec = when (kind) {
            ExportKind.WEBM -> "libopus"
            ExportKind.MP3 -> "libmp3lame"
            ExportKind.WAV -> "pcm_s16le"
            else -> "aac"
        }
        val bitrate = if (kind == ExportKind.WAV) emptyList() else listOf("-b:a", "${settings.audioBitrateKbps}k")
        // Opus only knows 48 kHz.
        val rate = if (kind == ExportKind.WEBM) "48000" else "44100"
        return listOf("-c:a", codec) + bitrate + listOf("-ac", "2", "-ar", rate)
    }

    private fun buildFilterChain(video: VideoInfo, settings: EncoderSettings): String {
        val parts = mutableListOf<String>()
        val cap = settings.resolution.maxHeight
        // Only shrink; scaling up would spend bytes for no visible gain.
        if (cap != null && video.height > cap) {
            val outH = (cap / 2) * 2
            if (outH >= 2) {
                // -2 lets ffmpeg derive the width from the height and keep it even,
                // which yuv420p requires.
                parts += "scale=-2:$outH"
            }
        }
        return parts.joinToString(",")
    }

    private fun seconds(value: Double): String =
        String.format(Locale.ROOT, "%.3f", value)

    /** Human readable command, used for the debug log and error messages. */
    fun describe(args: Array<String>): String =
        args.joinToString(" ") { arg ->
            if (arg.contains(' ') || arg.contains('\'')) "'" + arg.replace("'", "'\\''") + "'" else arg
        }
}
