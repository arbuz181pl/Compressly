package com.compressly.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JobErrorTest {

    @Test
    fun `a full disk is recognised from ffmpeg and from java`() {
        assertEquals(JobError.SPACE, JobError.from("av_interleaved_write_frame(): No space left on device"))
        assertEquals(JobError.SPACE, JobError.from("java.io.IOException: write failed: ENOSPC (No space left on device)"))
    }

    @Test
    fun `a deleted source is not called damaged`() {
        assertEquals(JobError.MISSING, JobError.from("java.io.FileNotFoundException: open failed: ENOENT (No such file or directory)"))
        assertEquals(JobError.MISSING, JobError.from("java.io.IOException: Cannot read source video"))
    }

    @Test
    fun `lost access asks to pick the file again`() {
        assertEquals(JobError.PERMISSION, JobError.from("java.lang.SecurityException: Permission Denial: opening provider"))
    }

    @Test
    fun `damaged files and unknown reasons`() {
        assertEquals(JobError.DAMAGED, JobError.from("in.mp4: Invalid data found when processing input"))
        assertEquals(JobError.OTHER, JobError.from("FFmpeg exited with code 1"))
        assertEquals(JobError.OTHER, JobError.from(null))
    }

    @Test
    fun `room is kept for the copy and the result`() {
        val spare = JobError.bytesNeeded(0L, 0L)
        assertTrue(spare > 0L)
        assertEquals(spare + 100L + 2 * 40L, JobError.bytesNeeded(100L, 40L))
    }
}
