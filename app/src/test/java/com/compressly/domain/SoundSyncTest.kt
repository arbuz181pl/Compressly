package com.compressly.domain

import com.compressly.domain.SoundSync.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundSyncTest {

    /** Plays for [seconds] with a player that needs [settleMs] after every seek; returns seeks and the last gap. */
    private fun play(startLateMs: Long, settleMs: Long, seconds: Int = 20, loopMs: Long = 0L): Pair<Int, Long> {
        val sync = SoundSync()
        var position = -startLateMs.toDouble()
        var speed = 1f
        var silentUntil = 0L
        var seeks = 0
        for (now in 0L..seconds * 1000L step 33L) {
            if (now >= silentUntil) position += 33 * speed
            if (loopMs > 0 && position >= loopMs) position -= loopMs
            val want = if (loopMs > 0) now % loopMs else now
            when (val s = sync.step(position.toLong(), want, now, loopMs)) {
                is Step.Seek -> { seeks++; position = s.ms.toDouble(); silentUntil = now + settleMs }
                is Step.Speed -> speed = s.value
            }
        }
        val end = seconds * 1000L / 33 * 33
        return seeks to SoundSync.gap(position.toLong(), if (loopMs > 0) end % loopMs else end, loopMs)
    }

    @Test
    fun `a slow player is caught up without seeking`() {
        val (seeks, gap) = play(startLateMs = 300, settleMs = 250)
        assertEquals(0, seeks)
        assertTrue("$gap", gap in -80..80)
    }

    @Test
    fun `a seek that takes long does not cause another one`() {
        val (seeks, gap) = play(startLateMs = 2_000, settleMs = 350)
        assertEquals(1, seeks)
        assertTrue("$gap", gap in -80..80)
    }

    @Test
    fun `a loop starts over without a seek`() {
        assertEquals(0, play(startLateMs = 0, settleMs = 250, loopMs = 1_700).first)
        assertEquals(30, SoundSync.gap(position = 1_690, want = 20, loopMs = 1_700))
    }

    @Test
    fun `a moved sound is followed at once`() {
        assertEquals(Step.Seek(9_000), SoundSync().step(position = 1_000, want = 9_000, clock = 0))
    }
}
