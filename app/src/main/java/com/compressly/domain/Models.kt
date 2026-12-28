package com.compressly.domain

import android.net.Uri
import kotlin.math.min

/** A video as discovered in MediaStore, with the metadata the editor needs. */
data class VideoInfo(
    val uri: Uri,
    val displayName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val hasAudio: Boolean,
    val dateAddedSeconds: Long,
) {
    val aspectRatio: Float
        get() = if (height > 0) width.toFloat() / height else 16f / 9f

    /** What "1080p" stands for: the height of a wide video, the width of an upright one. */
    val shortSide: Int get() = min(width, height)

    val resolutionLabel: String
        get() = if (width <= 0 || height <= 0) "Unknown" else "${shortSide}p"

    val shortName: String
        get() = displayName.substringBeforeLast('.').take(42)
}

/** Half-open interval `[startMs, endMs)` in milliseconds. */
data class TrimRange(val startMs: Long, val endMs: Long) {

    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)

    fun clampedTo(durationMs: Long): TrimRange {
        val start = startMs.coerceIn(0L, durationMs)
        val end = endMs.coerceIn(start, durationMs)
        return TrimRange(start, end)
    }

    companion object {
        fun full(durationMs: Long) = TrimRange(0L, durationMs)
    }
}

enum class VideoCodec(val label: String, val shortLabel: String) {
    H264("H.264 (AVC)", "H.264"),
    HEVC("H.265 (HEVC)", "H.265"),
    MPEG4("MPEG-4 Part 2", "MP4v"),
}

/**
 * How the video is encoded, ordered fastest to slowest. [CHIP] is the phone's own video encoder; the
 * others are x264/x265 presets on the processor, and [CHIP] falls back to its name there.
 */
enum class SpeedPreset(val ffmpegName: String, val label: String) {
    CHIP("veryfast", "Video chip"),
    ULTRAFAST("ultrafast", "Fastest"),
    SUPERFAST("superfast", "Super fast"),
    VERYFAST("veryfast", "Very fast"),
    FASTER("faster", "Faster"),
    MEDIUM("medium", "Balanced"),
    SLOW("slow", "Slow"),
    SLOWER("slower", "Slower"),
    VERYSLOW("veryslow", "Slowest"),
}

enum class ResolutionOption(val label: String, val shortLabel: String, val maxHeight: Int?) {
    ORIGINAL("Keep original", "Original", null),
    UHD("2160p", "2160p", 2160),
    FHD("1080p", "1080p", 1080),
    HD("720p", "720p", 720),
    SD("480p", "480p", 480),
}

data class EncoderSettings(
    val codec: VideoCodec = VideoCodec.H264,
    /** x264/x265 quality. Lower means better quality and larger output; 18 (visually lossless) to 40. */
    val crf: Int = 28,
    val resolution: ResolutionOption = ResolutionOption.FHD,
    val speed: SpeedPreset = SpeedPreset.CHIP,
    val audioBitrateKbps: Int = 128,
    val keepAudio: Boolean = true,
    /** Caps the output frame rate, often the biggest size lever after CRF. */
    val fpsCap: Int? = null,
    /** Hard output size limit. When set, [videoBitrateKbps] replaces [crf]; see [SizeFit]. */
    val targetBytes: Long? = null,
    /** Video bitrate chosen for [targetBytes]; null when the clip is too long to fit. */
    val videoBitrateKbps: Int? = null,
) {
    val cannotFit: Boolean get() = targetBytes != null && videoBitrateKbps == null

    /** Phones only promise encoders for these two, and only plain MP4 files are made this way. */
    val usesChip: Boolean get() = speed == SpeedPreset.CHIP && codec != VideoCodec.MPEG4
}

/** One-tap configurations, plus the Custom state the user lands in by editing anything. */
enum class CompressionPreset(
    val label: String,
    val blurb: String,
    /** False for [CUSTOM], which records hand-tuning rather than applying a preset. */
    val isPreset: Boolean = true,
) {
    EXTREME("Extreme", "Smallest file"),
    BALANCED("Balanced", "Good for sharing"),
    QUALITY("Quality", "Near-original look"),
    CUSTOM("Custom", "Tuned by hand", isPreset = false),
    ;

    /**
     * Settings this preset stands for. Resolution never upscales: the chosen cap is the
     * smallest one that still contains the source.
     */
    fun settingsFor(source: VideoInfo): EncoderSettings = when (this) {
        EXTREME -> EncoderSettings(
            codec = VideoCodec.H264,
            crf = 33,
            resolution = capFor(source.shortSide, ResolutionOption.SD),
            speed = SpeedPreset.CHIP,
            audioBitrateKbps = 96,
            fpsCap = 30,
        )
        BALANCED -> EncoderSettings(
            codec = VideoCodec.H264,
            crf = 28,
            resolution = capFor(source.shortSide, ResolutionOption.FHD),
            speed = SpeedPreset.CHIP,
            audioBitrateKbps = 128,
            fpsCap = null,
        )
        QUALITY -> EncoderSettings(
            codec = VideoCodec.H264,
            crf = 21,
            resolution = capFor(source.shortSide, ResolutionOption.ORIGINAL),
            speed = SpeedPreset.CHIP,
            audioBitrateKbps = 192,
            fpsCap = null,
        )
        // Never applied: selecting Custom leaves the user's own settings untouched.
        CUSTOM -> EncoderSettings()
    }
}

/**
 * The resolution option matching the source's shorter side: the smallest cap that still
 * contains it. Picking the largest fitting cap would label a 720p source as 2160p.
 * Falls back to ORIGINAL when the source is larger than every option.
 */
private fun capFor(shortSide: Int, fallback: ResolutionOption): ResolutionOption {
    if (shortSide <= 0) return fallback
    return ResolutionOption.entries
        .filter { it.maxHeight != null && shortSide <= it.maxHeight }
        .minByOrNull { it.maxHeight ?: Int.MAX_VALUE }
        ?: ResolutionOption.ORIGINAL
}

/**
 * The preset whose settings for [source] exactly match [settings], otherwise
 * [CompressionPreset.CUSTOM] once anything has been hand-tuned.
 */
fun presetMatching(source: VideoInfo, settings: EncoderSettings): CompressionPreset =
    CompressionPreset.entries.firstOrNull { it.isPreset && it.settingsFor(source) == settings }
        ?: CompressionPreset.CUSTOM

enum class JobStatus {
    QUEUED, RUNNING, COMPLETED, FAILED, CANCELLED;

    val isTerminal: Boolean get() = this == COMPLETED || this == FAILED || this == CANCELLED
}

data class CompressResult(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val elapsedMs: Long,
)

data class CompressJob(
    val id: String,
    val video: VideoInfo,
    val trim: TrimRange,
    val settings: EncoderSettings,
    /** Sanitised display name for the output file. */
    val outputName: String = OutputNaming.sanitize(
        OutputNaming.defaultFor(video.displayName) + "-compressed",
        video.displayName,
    ),
    val status: JobStatus = JobStatus.QUEUED,
    val progress: Float = 0f,
    /** Encoding speed as a multiple of realtime, e.g. 1.8 means 1.8x faster than playback. */
    val speed: Double = 0.0,
    val etaSeconds: Long? = null,
    val result: CompressResult? = null,
    val error: String? = null,
    /** Source byte size after trimming; the baseline for the savings calculation. */
    val trimmedSourceBytes: Long = video.sizeBytes,
    /** Set for studio exports; [video] and [trim] then only describe the job in lists. */
    val project: EditProject? = null,
    val projectFps: Double = 30.0,
    val kind: ExportKind = ExportKind.MP4,
) {
    /** Edits with several clips, texts or sounds need FFmpeg, which works on the processor. */
    fun usesChip(fps: Double): Boolean =
        project == null && kind == ExportKind.MP4 && SizeEstimator.chipSuits(video, settings, fps)

    /** 0 when there is no fair comparison: photos, or a sound or GIF made from a video. */
    val savedBytes: Long
        get() = if (trimmedSourceBytes <= 0L) 0L else result?.let { trimmedSourceBytes - it.sizeBytes } ?: 0L

    val savedFraction: Float
        get() = if (result == null || trimmedSourceBytes <= 0L) 0f
        else (savedBytes.toFloat() / trimmedSourceBytes).coerceIn(0f, 1f)
}
