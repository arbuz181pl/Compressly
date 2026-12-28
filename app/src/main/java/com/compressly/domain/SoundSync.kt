package com.compressly.domain

import kotlin.math.abs

/**
 * Keeps an extra player in step with the picture without being heard.
 *
 * A seek empties the player's sound buffer, and refilling it makes the player late again. Seeking for every
 * small difference therefore turned into a stutter. A small difference is now caught up by playing a touch
 * faster or slower, at the same pitch, and only a real jump causes a seek.
 */
class SoundSync {
    sealed interface Step {
        data class Seek(val ms: Long) : Step
        data class Speed(val value: Float) : Step
    }

    private var lastSeekAt = Long.MIN_VALUE / 2
    private var catchingUp = false

    /**
     * What to do when the player is at [position] but the picture asks for [want]. [clock] is any steady
     * clock in milliseconds, and [loopMs] the length of a repeating sound, or 0.
     */
    fun step(position: Long, want: Long, clock: Long, loopMs: Long = 0L): Step {
        val late = gap(position, want, loopMs)
        if (abs(late) > JUMP_MS && clock - lastSeekAt > REST_MS) {
            lastSeekAt = clock
            catchingUp = false
            return Step.Seek(want)
        }
        catchingUp = abs(late) > if (catchingUp) CLOSE_MS else LOOSE_MS
        return Step.Speed(if (!catchingUp) 1f else if (late > 0) 1f + NUDGE else 1f - NUDGE)
    }

    companion object {
        /** More than this is a jump, such as a cut or a moved sound. */
        const val JUMP_MS = 500L
        /** How long a seek gets to settle before another one. */
        const val REST_MS = 1_500L
        const val LOOSE_MS = 70L
        const val CLOSE_MS = 20L
        const val NUDGE = 0.06f

        /** How far the player is behind; at the end of a loop, the start is close by. */
        fun gap(position: Long, want: Long, loopMs: Long): Long {
            val plain = want - position
            if (loopMs <= 0L) return plain
            val around = Math.floorMod(plain, loopMs)
            return if (around > loopMs / 2) around - loopMs else around
        }
    }
}
