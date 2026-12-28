package com.compressly.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EditProjectTest {

    @Test
    fun `split keeps every moment of the clip`() {
        val (left, right) = EditProject.splitTrim(TrimRange(1_000, 9_000), 1f, 3_000)!!
        assertEquals(TrimRange(1_000, 4_000), left)
        assertEquals(TrimRange(4_000, 9_000), right)
    }

    @Test
    fun `split on a sped up clip lands on the frame shown`() {
        val (left, _) = EditProject.splitTrim(TrimRange(0, 10_000), 2f, 2_500)!!
        assertEquals(5_000L, left.endMs)
    }

    @Test
    fun `split next to an edge is refused`() {
        assertNull(EditProject.splitTrim(TrimRange(0, 5_000), 1f, 50))
        assertNull(EditProject.splitTrim(TrimRange(0, 5_000), 1f, 4_950))
    }

    @Test
    fun `picture sizes are even and follow the shape`() {
        assertEquals(1920 to 1080, EditProject.sizeFor(1080, 16f / 9f))
        assertEquals(1080 to 1920, EditProject.sizeFor(1080, 9f / 16f))
        assertEquals(720 to 720, EditProject.sizeFor(720, 1f))
    }

    @Test
    fun `speed curves keep every moment in order`() {
        val trims = listOf(TrimRange(1_000, 9_000), TrimRange(0, 500), TrimRange(0, 150))
        for (curve in SpeedCurve.entries) for (trim in trims) for (at in listOf(trim.startMs, 400L, trim.endMs)) {
            val pieces = curve.pieces(trim, 1f, at.coerceIn(trim.startMs, trim.endMs))
            assertEquals(trim.startMs, pieces.first().first.startMs)
            assertEquals(trim.endMs, pieces.last().first.endMs)
            pieces.zipWithNext { a, b -> assertEquals(a.first.endMs, b.first.startMs) }
        }
    }

    @Test
    fun `neutral colours change nothing`() {
        val m = ColorAdjust.NEUTRAL.matrix()
        val identity = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f)
        identity.forEachIndexed { i, want -> assertEquals(want, m[i], 0.0001f) }
    }
}
