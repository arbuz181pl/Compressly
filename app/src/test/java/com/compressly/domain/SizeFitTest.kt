package com.compressly.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SizeFitTest {

    private val limit = SizeFit.DISCORD_FREE_BYTES

    private fun plan(
        seconds: Int,
        sourceBytes: Long = 2_000_000_000L,
        width: Int = 1920,
        height: Int = 1080,
        fps: Double = 30.0,
        withAudio: Boolean = true,
    ) = SizeFit.plan(limit, seconds * 1000L, sourceBytes, width, height, fps, withAudio)

    @Test
    fun `planned bitrate stays under the limit at every length that fits`() {
        for (seconds in 1..700) {
            val plan = plan(seconds)!!
            val bytes = (plan.videoKbps + plan.audioKbps) * 1000L * seconds / 8
            assertTrue("$seconds s gives $bytes bytes", bytes < limit)
        }
    }

    @Test
    fun `longer clips get a smaller picture`() {
        assertEquals(ResolutionOption.FHD, plan(30)!!.resolution)
        assertEquals(ResolutionOption.HD, plan(100)!!.resolution)
        assertEquals(ResolutionOption.SD, plan(300)!!.resolution)
    }

    @Test
    fun `clips past the maximum length are refused`() {
        val max = SizeFit.maxDurationMs(limit, withAudio = true)
        val atMax = SizeFit.plan(limit, max, 2_000_000_000L, 1920, 1080, 30.0, true)
        val pastMax = SizeFit.plan(limit, max + 1, 2_000_000_000L, 1920, 1080, 30.0, true)
        assertNotNull(atMax)
        assertNull(pastMax)
        assertNull(plan(0))
    }

    @Test
    fun `dropping audio allows a longer clip`() {
        assertTrue(SizeFit.maxDurationMs(limit, false) > SizeFit.maxDurationMs(limit, true))
        assertEquals(0, plan(30, withAudio = false)!!.audioKbps)
    }

    @Test
    fun `small sources are not inflated`() {
        val plan = plan(60, sourceBytes = 5_000_000L)!!
        assertTrue((plan.videoKbps + plan.audioKbps) * 1000L * 60 / 8 <= 5_000_000L)
    }

    @Test
    fun `high frame rates are capped only when bits are tight`() {
        assertEquals(30, plan(60, fps = 60.0)!!.fpsCap)
        assertNull(plan(10, fps = 60.0)!!.fpsCap)
        assertNull(plan(60, fps = 30.0)!!.fpsCap)
    }

    @Test
    fun `a retry lowers the bitrate past the overshoot`() {
        val next = SizeFit.retryKbps(2_000, actualBytes = 22_000_000L, targetBytes = limit)
        assertTrue(next * 22_000_000L / 2_000 < limit)
    }
}
