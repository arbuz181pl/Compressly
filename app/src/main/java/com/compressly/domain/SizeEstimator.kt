package com.compressly.domain

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Estimates the encoded output size before the job runs.
 *
 * CRF does not specify a bitrate, so we model it as bits-per-pixel-per-frame. The curve is
 * anchored on x264 measurements for 1080p30 (CRF 23 lands near 5 Mbit/s, i.e. ~0.080 bpp)
 * and decays by a factor of two per 6 CRF steps.
 */
object SizeEstimator {

    /** Size of a file with sound only. WAV is not compressed at all. */
    fun soundBytes(kind: ExportKind, settings: EncoderSettings, durationMs: Long): Long {
        val kbps = if (kind == ExportKind.WAV) 1411L else settings.audioBitrateKbps.toLong()
        return kbps * durationMs / 8
    }

    private const val BPP_AT_CRF_23 = 0.080
    private const val ASSUMED_FPS = 30.0

    /** The phone's encoder needs more bits than x264 for the same look. */
    const val CHIP_FACTOR = 1.3

    // HEVC is roughly 30-40% smaller than H.264 at equal perceptual quality.
    private fun codecFactor(codec: VideoCodec) = when (codec) {
        VideoCodec.H264 -> 1.0
        VideoCodec.HEVC -> 0.62
        VideoCodec.MPEG4 -> 1.25
    }

    /** The bitrate that stands for [crf] where only a bitrate can be asked for. */
    fun chipKbps(width: Int, height: Int, fps: Double, crf: Int, codec: VideoCodec): Int =
        (width.toDouble() * height * fps * bitsPerPixel(crf) * codecFactor(codec) * CHIP_FACTOR / 1000)
            .roundToInt().coerceAtLeast(150)

    fun bitsPerPixel(crf: Int): Double =
        BPP_AT_CRF_23 * 2.0.pow((23 - crf) / 6.0)

    /** Output pixel dimensions after applying [EncoderSettings.resolution]. */
    fun targetSize(source: VideoInfo, settings: EncoderSettings): Pair<Int, Int> {
        val w = max(2, source.width)
        val h = max(2, source.height)
        val cap = settings.resolution.maxHeight
            ?: return w to h
        if (h <= cap) return w to h
        // Cap on the long edge, then force even numbers for yuv420p.
        val scale = cap.toDouble() / h
        val outH = (cap / 2) * 2
        val outW = max(2, (w * scale).roundToInt() / 2 * 2)
        return outW to outH
    }

    /** Estimated output size in bytes for the trimmed clip. */
    fun estimateBytes(
        source: VideoInfo,
        trim: TrimRange,
        settings: EncoderSettings,
        sourceFps: Double = ASSUMED_FPS,
    ): Long {
        val audioKbps = if (settings.keepAudio && source.hasAudio) settings.audioBitrateKbps else 0
        if (settings.targetBytes != null && settings.videoBitrateKbps != null) {
            // Bitrate mode: the size follows directly from the bitrate. kbps * ms = bits.
            return (settings.videoBitrateKbps + audioKbps) * trim.durationMs / 8
        }
        val (w, h) = targetSize(source, settings)
        return estimateBytesFor(
            width = w,
            height = h,
            sourceFps = sourceFps,
            fpsCap = settings.fpsCap,
            crf = settings.crf,
            codec = settings.codec,
            audioBitrateKbps = audioKbps,
            seconds = trim.durationMs / 1000.0,
            chip = settings.usesChip,
        )
    }

    /**
     * Pure size model, kept free of Android types so it can be unit tested.
     */
    fun estimateBytesFor(
        width: Int,
        height: Int,
        sourceFps: Double,
        fpsCap: Int?,
        crf: Int,
        codec: VideoCodec,
        audioBitrateKbps: Int,
        seconds: Double,
        chip: Boolean = false,
    ): Long {
        val fps = min(sourceFps, (fpsCap ?: sourceFps).toDouble()).coerceAtLeast(1.0)

        val videoBitrate = width.toDouble() * height * fps * bitsPerPixel(crf) * codecFactor(codec) *
            if (chip) CHIP_FACTOR else 1.0
        val audioBitrate = audioBitrateKbps * 1000.0
        val bytes = ((videoBitrate + audioBitrate) * seconds / 8.0)
        return bytes.toLong().coerceAtLeast(64L * 1024L)
    }

    /**
     * Source bytes that correspond to the trimmed range, so savings compare like with like.
     */
    fun trimmedSourceBytes(source: VideoInfo, trim: TrimRange): Long {
        if (source.durationMs <= 0L || source.sizeBytes <= 0L) return source.sizeBytes
        val fraction = (trim.durationMs.toDouble() / source.durationMs).coerceIn(0.0, 1.0)
        return (source.sizeBytes * fraction).toLong()
    }
}
