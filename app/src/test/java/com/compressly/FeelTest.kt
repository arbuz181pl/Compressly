package com.compressly

import com.compressly.core.Feel
import org.junit.Assert.assertTrue
import org.junit.Test

class FeelTest {

    @Test
    fun `everyday touches stay weaker than the moments that matter`() {
        fun peak(feel: Feel) = feel.strokes.maxOf { it.strength }
        assertTrue(peak(Feel.TAP) < peak(Feel.CUT))
        assertTrue(peak(Feel.NOTCH) < peak(Feel.EDGE))
    }

    @Test
    fun `the chosen level weakens every stroke, and the highest makes faint ones clear`() {
        Feel.entries.flatMap { it.strokes.toList() }.map { it.strength }.forEach {
            assertTrue(Feel.felt(it, 1f) >= it)
            assertTrue(Feel.felt(it, 0.5f) < Feel.felt(it, 1f))
            assertTrue(Feel.felt(it, 0.1f) > 0f)
        }
    }

    @Test
    fun `every stroke is one the system accepts`() {
        Feel.entries.flatMap { it.strokes.toList() }.forEach {
            assertTrue(it.strength > 0f && it.strength <= 1f)
            assertTrue(it.pauseMs in 0..1000)
        }
    }
}
