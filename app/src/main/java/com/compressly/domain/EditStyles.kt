package com.compressly.domain

import kotlin.math.pow

/**
 * How one clip gives way to the next. The old clip freezes on its last picture while the new
 * one plays, so a transition never changes the length of the project.
 */
enum class Transition(val ffmpeg: String?) {
    NONE(null),
    DISSOLVE("fade"),
    BLACK("fadeblack"),
    WHITE("fadewhite"),
    SLIDE("slideleft"),
    WIPE("wipeleft"),
    CIRCLE("circleopen"),
}

/** Speed changes inside one clip, made of short pieces that each have a steady speed. */
enum class SpeedCurve {
    /** Slows right down around one moment and picks up again. */
    MOMENT,
    FASTER,
    SLOWER;

    /** Pieces of [trim] in order, multiplying speeds by [base]. [atMs] is the moment in the source. */
    fun pieces(trim: TrimRange, base: Float, atMs: Long): List<Pair<TrimRange, Float>> {
        val cuts: List<Pair<Long, Float>> = when (this) {
            MOMENT -> listOf(
                trim.startMs to 1f, atMs - 700 to 0.7f, atMs - 450 to 0.5f, atMs - 200 to 0.3f,
                atMs + 300 to 0.5f, atMs + 550 to 0.7f, atMs + 800 to 1f,
            )
            FASTER -> steps(trim) { 4f.pow(it) }
            SLOWER -> steps(trim) { 0.25f.pow(it) }
        }
        val pieces = mutableListOf<Pair<TrimRange, Float>>()
        cuts.forEachIndexed { i, (from, factor) ->
            val start = pieces.lastOrNull()?.first?.endMs ?: trim.startMs
            val next = cuts.getOrNull(i + 1)?.first?.coerceIn(trim.startMs, trim.endMs) ?: trim.endMs
            val speed = (base * factor).coerceIn(0.25f, 4f)
            // A sliver joins the piece before it.
            if (next - start >= MIN_MS || (pieces.isEmpty() && next == trim.endMs)) {
                pieces += TrimRange(start, next) to speed
            } else if (next == trim.endMs && next > start && pieces.isNotEmpty()) {
                val last = pieces.removeAt(pieces.lastIndex)
                pieces += last.first.copy(endMs = next) to last.second
            }
        }
        return pieces
    }

    private fun steps(trim: TrimRange, factor: (Float) -> Float): List<Pair<Long, Float>> {
        val count = (trim.durationMs / 300).coerceIn(2, 8).toInt()
        return (0 until count).map { trim.startMs + trim.durationMs * it / count to factor(it / (count - 1f)) }
    }

    private companion object {
        const val MIN_MS = 120L
    }
}

/** What fills the picture around a clip of another shape. */
enum class Backdrop { BLACK, BLUR, CROP }

/** How a text comes in. All but [NONE] also fade out at the end. */
enum class TextMotion { NONE, FADE, RISE, POP }

/** What an export writes. */
enum class ExportKind(val extension: String, val mime: String) {
    MP4(".mp4", "video/mp4"),
    MOV(".mov", "video/quicktime"),
    MKV(".mkv", "video/x-matroska"),
    WEBM(".webm", "video/webm"),
    M4A(".m4a", "audio/mp4"),
    MP3(".mp3", "audio/mpeg"),
    WAV(".wav", "audio/x-wav"),
    GIF(".gif", "image/gif");

    val isVideo: Boolean get() = mime.startsWith("video")
    val isSound: Boolean get() = mime.startsWith("audio")

    /** Short name for buttons, such as "MP4". */
    val label: String get() = extension.drop(1).uppercase()

    /** Public folder the file is saved in. */
    val folder: String get() = if (isVideo) "Movies" else if (isSound) "Music" else "Pictures"
}
