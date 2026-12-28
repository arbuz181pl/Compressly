package com.compressly.domain

import android.net.Uri
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** One piece of video on the main track. Clips play back to back in list order. */
data class ClipItem(
    val video: VideoInfo,
    val trim: TrimRange,
    val speed: Float = 1f,
    /** 1 is the recorded level; up to 2 boosts it. */
    val volume: Float = 1f,
    /** Clockwise quarter turns, 0..3. */
    val quarterTurns: Int = 0,
    val mirrored: Boolean = false,
    /** 1 shows the whole clip; up to 4 moves closer. */
    val zoom: Float = 1f,
    /** Where the visible part sits when the clip is larger than the picture; -1..1. */
    val panX: Float = 0f,
    val panY: Float = 0f,
    /** Blends frames in slow motion. */
    val smooth: Boolean = false,
    /** From the clip before this one. */
    val transition: Transition = Transition.NONE,
    val id: String = UUID.randomUUID().toString(),
) {
    /** Length on the timeline, after the speed change. */
    val durationMs: Long get() = (trim.durationMs / speed).roundToLong()

    val turnedWidth: Int get() = if (quarterTurns % 2 == 0) video.width else video.height
    val turnedHeight: Int get() = if (quarterTurns % 2 == 0) video.height else video.width
}

/** Music, a recording, or the sound of another video, laid over the clips. */
data class SoundItem(
    val uri: Uri,
    val name: String,
    val sourceDurationMs: Long,
    val trim: TrimRange,
    val startMs: Long = 0L,
    val volume: Float = 1f,
    val fadeIn: Boolean = false,
    val fadeOut: Boolean = false,
    /** Repeats the trimmed part until the video ends. */
    val loop: Boolean = false,
    /** Recorded speech. Music is turned down under it when [EditProject.duck] is on. */
    val voice: Boolean = false,
    val id: String = UUID.randomUUID().toString(),
) {
    /** End on the timeline, cut off where the video ends. */
    fun endMs(projectMs: Long): Long =
        if (loop) projectMs else min(projectMs, startMs + trim.durationMs)

    fun lengthMs(projectMs: Long): Long = (endMs(projectMs) - startMs).coerceAtLeast(0L)
}

/** A second video or a photo shown on top of the clips. */
data class LayerItem(
    val video: VideoInfo,
    val trim: TrimRange,
    val startMs: Long = 0L,
    val volume: Float = 1f,
    /** Centre, as a fraction of the picture. */
    val x: Float = 0.76f,
    val y: Float = 0.26f,
    /** Width as a fraction of the picture's width. */
    val size: Float = 0.36f,
    val id: String = UUID.randomUUID().toString(),
) {
    val ratio: Float get() = video.width.toFloat() / max(1, video.height)

    fun endMs(projectMs: Long): Long = min(projectMs, startMs + trim.durationMs)
}

data class TextItem(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    /** Centre of the text, as a fraction of the picture. */
    val x: Float = 0.5f,
    val y: Float = 0.8f,
    /** Letter height as a fraction of the picture's shorter side. */
    val size: Float = 0.1f,
    val color: Int = 0xFFFFFDF6.toInt(),
    val boxed: Boolean = true,
    val motion: TextMotion = TextMotion.NONE,
    val id: String = UUID.randomUUID().toString(),
)

enum class CanvasShape(val label: String, val ratio: Float?) {
    ORIGINAL("", null),
    TALL("9:16", 9f / 16f),
    PORTRAIT("4:5", 4f / 5f),
    SQUARE("1:1", 1f),
    WIDE("16:9", 16f / 9f),
}

/** Brightness runs -1..1; contrast and saturation are multipliers around 1. */
data class ColorAdjust(
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    /** Positive is warmer, negative is cooler; -1..1. */
    val warmth: Float = 0f,
) {
    val isNeutral: Boolean get() = this == NEUTRAL

    /**
     * Row-major 3x3 RGB matrix followed by the offset shared by the three channels, in 0..1.
     * The preview and FFmpeg both use this, so what is shown is what gets saved.
     */
    fun matrix(): FloatArray {
        val inv = 1f - saturation
        val r = 0.2126f * inv
        val g = 0.7152f * inv
        val b = 0.0722f * inv
        val red = contrast * (1f + 0.18f * warmth)
        val blue = contrast * (1f - 0.18f * warmth)
        return floatArrayOf(
            (r + saturation) * red, g * red, b * red,
            r * contrast, (g + saturation) * contrast, b * contrast,
            r * blue, g * blue, (b + saturation) * blue,
            0.5f * (1f - contrast) + brightness * 0.35f,
        )
    }

    companion object {
        val NEUTRAL = ColorAdjust()
    }
}

/** One-tap colour looks; each is just a set of slider positions. */
enum class Look(val adjust: ColorAdjust) {
    NONE(ColorAdjust.NEUTRAL),
    VIVID(ColorAdjust(contrast = 1.12f, saturation = 1.4f)),
    WARM(ColorAdjust(saturation = 1.1f, warmth = 0.6f)),
    COOL(ColorAdjust(saturation = 0.95f, warmth = -0.6f)),
    FADED(ColorAdjust(brightness = 0.12f, contrast = 0.82f, saturation = 0.75f)),
    MONO(ColorAdjust(contrast = 1.1f, saturation = 0f)),
}

/** Everything the studio edits. Immutable, so undo is a list of earlier copies. */
data class EditProject(
    val clips: List<ClipItem> = emptyList(),
    val sounds: List<SoundItem> = emptyList(),
    val texts: List<TextItem> = emptyList(),
    val layers: List<LayerItem> = emptyList(),
    val shape: CanvasShape = CanvasShape.ORIGINAL,
    val backdrop: Backdrop = Backdrop.BLACK,
    val adjust: ColorAdjust = ColorAdjust.NEUTRAL,
    /** 0..1: how dark the corners get. */
    val vignette: Float = 0f,
    /** Turns the music down while the clips or a voice-over can be heard. */
    val duck: Boolean = false,
    val fadeIn: Boolean = false,
    val fadeOut: Boolean = false,
) {
    val durationMs: Long get() = clips.sumOf { it.durationMs }

    val ratio: Float
        get() = shape.ratio ?: clips.firstOrNull()
            ?.let { it.turnedWidth.toFloat() / max(1, it.turnedHeight) }
            ?.takeIf { it > 0f } ?: (16f / 9f)

    fun startOf(index: Int): Long = clips.take(index).sumOf { it.durationMs }

    /** Length of the transition into the clip at [index]; 0 when there is none. */
    fun transitionMs(index: Int): Long {
        val clip = clips.getOrNull(index) ?: return 0L
        if (index == 0 || clip.transition == Transition.NONE) return 0L
        return min(TRANSITION_MS, clip.durationMs / 2)
    }

    /** The clip under [ms], or the last one when [ms] is at the very end. */
    fun indexAt(ms: Long): Int {
        var end = 0L
        clips.forEachIndexed { index, clip ->
            end += clip.durationMs
            if (ms < end) return index
        }
        return clips.lastIndex
    }

    /** The only clip, when nothing but its length was changed. Such an edit can take the fast way out. */
    val onlyCut: ClipItem?
        get() = clips.singleOrNull()?.takeIf { clip ->
            clip.video.sizeBytes > 0L &&
                clip == ClipItem(clip.video, clip.trim, id = clip.id, transition = clip.transition, smooth = clip.smooth) &&
                copy(backdrop = Backdrop.BLACK, duck = false) == EditProject(clips)
        }

    /** Source bytes behind the parts that are kept, or 0 when photos make that meaningless. */
    val sourceBytes: Long
        get() = if (clips.any { it.video.sizeBytes <= 0L }) 0L
        else clips.sumOf { SizeEstimator.trimmedSourceBytes(it.video, it.trim) }

    val hasSound: Boolean
        get() = sounds.any { it.volume > 0f } || layers.any { it.video.hasAudio && it.volume > 0f } ||
            clips.any { it.video.hasAudio && it.volume > 0f }

    /** Picture size before the resolution cap: the sharpest clip decides. */
    fun pictureSize(): Pair<Int, Int> {
        val short = clips.maxOfOrNull { min(it.turnedWidth, it.turnedHeight) }?.takeIf { it > 1 } ?: 720
        return sizeFor(short, ratio)
    }

    /**
     * Stand-in for the size model and the presets, which think in landscape. Turning the
     * picture on its side keeps the pixel count and makes "1080p" mean the shorter side.
     */
    fun asVideo(): VideoInfo {
        val (w, h) = pictureSize()
        val first = clips.first().video
        return first.copy(
            width = max(w, h),
            height = min(w, h),
            durationMs = durationMs,
            sizeBytes = sourceBytes,
            hasAudio = hasSound,
        )
    }

    fun outputSize(settings: EncoderSettings): Pair<Int, Int> {
        val (w, h) = pictureSize()
        val short = min(min(w, h), settings.resolution.maxHeight ?: Int.MAX_VALUE)
        return sizeFor(short, ratio)
    }

    /** Cuts the clip under [ms] in two. Null when the cut would leave a sliver. */
    fun splitAt(ms: Long): EditProject? {
        val index = indexAt(ms)
        val clip = clips.getOrNull(index) ?: return null
        val (left, right) = splitTrim(clip.trim, clip.speed, ms - startOf(index)) ?: return null
        val parts = listOf(clip.copy(trim = left), clip.copy(trim = right, transition = Transition.NONE, id = UUID.randomUUID().toString()))
        return copy(clips = clips.take(index) + parts + clips.drop(index + 1))
    }

    fun moveClip(id: String, by: Int): EditProject {
        val from = clips.indexOfFirst { it.id == id }
        val to = from + by
        if (from < 0 || to !in clips.indices) return this
        return copy(clips = clips.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** Drops or shortens overlays that no longer fit after the clips got shorter. */
    fun tidied(): EditProject {
        val total = durationMs
        return copy(
            sounds = sounds.filter { it.startMs < total },
            layers = layers.filter { it.startMs < total },
            texts = texts.filter { it.startMs < total }.map { it.copy(endMs = min(it.endMs, total)) },
        )
    }

    companion object {
        const val MIN_PIECE_MS = 200L
        const val TRANSITION_MS = 600L

        fun sizeFor(short: Int, ratio: Float): Pair<Int, Int> {
            fun even(v: Float) = max(2, (v / 2f).roundToInt() * 2)
            val s = short.toFloat()
            return if (ratio >= 1f) even(s * ratio) to even(s) else even(s) to even(s / ratio)
        }

        /** [atMs] is measured on the timeline, so it is scaled by the speed. */
        fun splitTrim(trim: TrimRange, speed: Float, atMs: Long): Pair<TrimRange, TrimRange>? {
            val cut = trim.startMs + (atMs * speed).roundToLong()
            if (cut - trim.startMs < MIN_PIECE_MS || trim.endMs - cut < MIN_PIECE_MS) return null
            return TrimRange(trim.startMs, cut) to TrimRange(cut, trim.endMs)
        }
    }
}
