package com.compressly.domain

import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Picks encoder settings that make a clip land under a fixed file size.
 *
 * CRF cannot promise a size, so a fitted job is encoded at a target bitrate instead, and the
 * picture is scaled down when that bitrate is too thin for the source resolution.
 */
object SizeFit {

    /** Discord's upload limit for free accounts, in decimal megabytes to stay on the safe side. */
    const val DISCORD_FREE_BYTES = 20_000_000L

    /** Share of the limit we aim for; the rest absorbs container overhead and bitrate drift. */
    private const val SAFETY = 0.94

    private const val MIN_VIDEO_KBPS = 150
    private const val MIN_AUDIO_KBPS = 64

    /** Below this many bits per pixel H.264 turns blocky and a smaller picture looks better. */
    private const val MIN_BITS_PER_PIXEL = 0.04

    data class Plan(
        val videoKbps: Int,
        val audioKbps: Int,
        val resolution: ResolutionOption,
        val fpsCap: Int?,
    )

    /** Longest clip that still gets the minimum bitrates. */
    fun maxDurationMs(targetBytes: Long, withAudio: Boolean): Long {
        val minKbps = MIN_VIDEO_KBPS + if (withAudio) MIN_AUDIO_KBPS else 0
        // bits / kbps is milliseconds.
        return (targetBytes * SAFETY * 8.0 / minKbps).toLong()
    }

    /** Null when the clip is empty or too long to fit at a watchable bitrate. */
    fun plan(
        targetBytes: Long,
        durationMs: Long,
        sourceBytes: Long,
        width: Int,
        height: Int,
        fps: Double,
        withAudio: Boolean,
    ): Plan? {
        if (durationMs <= 0L || durationMs > maxDurationMs(targetBytes, withAudio)) return null

        val budgetKbps = targetBytes * SAFETY * 8.0 / durationMs
        val audioKbps = when {
            !withAudio -> 0
            budgetKbps >= 1_500 -> 128
            budgetKbps >= 600 -> 96
            else -> MIN_AUDIO_KBPS
        }
        // Spending more than the source's own bitrate only makes the file bigger.
        val sourceKbps = if (sourceBytes > 0L) sourceBytes * 8.0 / durationMs else Double.MAX_VALUE
        val videoKbps = (min(budgetKbps, sourceKbps) - audioKbps).toInt().coerceAtLeast(MIN_VIDEO_KBPS)

        val fpsCap = if (fps > 31.0 && videoKbps < 5_000) 30 else null
        val outputFps = min(fps, (fpsCap ?: Int.MAX_VALUE).toDouble()).coerceAtLeast(1.0)

        return Plan(
            videoKbps = videoKbps,
            audioKbps = audioKbps,
            resolution = resolutionFor(width, height, outputFps, videoKbps),
            fpsCap = fpsCap,
        )
    }

    /** Bitrate for another attempt after an encode came out at [actualBytes], over the limit. */
    fun retryKbps(videoKbps: Int, actualBytes: Long, targetBytes: Long): Int =
        (videoKbps * SAFETY * targetBytes / actualBytes).roundToInt().coerceAtLeast(1)

    private fun resolutionFor(width: Int, height: Int, fps: Double, videoKbps: Int): ResolutionOption {
        if (width <= 0 || height <= 0) return ResolutionOption.HD
        val options = listOf(ResolutionOption.FHD, ResolutionOption.HD, ResolutionOption.SD)
        return options.firstOrNull { option ->
            val outHeight = min(height, option.maxHeight ?: height).toDouble()
            val outWidth = width * outHeight / height
            videoKbps * 1000.0 / (outWidth * outHeight * fps) >= MIN_BITS_PER_PIXEL
        } ?: ResolutionOption.SD
    }
}

/**
 * Re-derives the size-limited settings for this clip. Settings without a size limit are
 * returned as they are. When the clip cannot fit, [EncoderSettings.videoBitrateKbps] is null.
 */
fun EncoderSettings.fittedTo(source: VideoInfo, trim: TrimRange, fps: Double = 30.0): EncoderSettings {
    val target = targetBytes ?: return this
    val plan = SizeFit.plan(
        targetBytes = target,
        durationMs = trim.durationMs,
        sourceBytes = SizeEstimator.trimmedSourceBytes(source, trim),
        width = source.width,
        height = source.height,
        fps = fps,
        withAudio = keepAudio && source.hasAudio,
    ) ?: return copy(videoBitrateKbps = null)
    return copy(
        // H.264 is the codec Discord plays inline on every platform.
        codec = VideoCodec.H264,
        videoBitrateKbps = plan.videoKbps,
        audioBitrateKbps = if (plan.audioKbps > 0) plan.audioKbps else audioBitrateKbps,
        resolution = plan.resolution,
        fpsCap = plan.fpsCap,
    )
}
