package com.compressly.engine

import com.compressly.domain.TextMotion
import com.compressly.domain.ExportKind
import com.compressly.domain.Backdrop
import com.compressly.domain.ColorAdjust
import com.compressly.domain.EncoderSettings
import com.compressly.domain.SpeedPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectArgsTest {

    private val clip = ProjectArgs.Clip("/a.mp4", 1_000, 4_000, 1f, 1f, 0, false, true)
    private val sound = ProjectArgs.Sound("/m.mp3", 0, 3_000, 500, 3_000, 0.5f, false, true, false)

    private fun build(
        clips: List<ProjectArgs.Clip> = listOf(clip),
        sounds: List<ProjectArgs.Sound> = emptyList(),
        overlays: List<ProjectArgs.Overlay> = emptyList(),
        settings: EncoderSettings = EncoderSettings(),
        backdrop: Backdrop = Backdrop.BLACK,
        kind: ExportKind = ExportKind.MP4,
        layers: List<ProjectArgs.Layer> = emptyList(),
        duck: Boolean = false,
    ) = ProjectArgs.build(
        clips, sounds, overlays, 1280, 720, 30.0, backdrop, ColorAdjust.NEUTRAL, false, false, settings, "/o.mp4", kind, layers, 0.5f, duck,
    ).toList()

    private fun List<String>.graph() = this[indexOf("-filter_complex") + 1]

    @Test
    fun `output length follows clip speed`() {
        val args = build(listOf(clip, clip.copy(speed = 2f)))
        assertEquals("6.000", args[args.lastIndexOf("-t") + 1])
        assertTrue("concat=n=2:v=1:a=0" in args.graph())
    }

    @Test
    fun `silent clip gets silence so the join still works`() {
        val graph = build(listOf(clip, clip.copy(hasAudio = false))).graph()
        assertTrue("anullsrc" in graph)
    }

    @Test
    fun `sound inputs come after the text pictures`() {
        val args = build(sounds = listOf(sound), overlays = listOf(ProjectArgs.Overlay("/t.png", 10, 20, 0, 900)))
        val inputs = args.indices.filter { args[it] == "-i" }.map { args[it + 1] }
        assertEquals(listOf("/a.mp4", "/t.png", "/m.mp3"), inputs)
        assertTrue("[2:a:0]" in args.graph())
        assertTrue("adelay=500:all=1" in args.graph())
    }

    @Test
    fun `music plays even when no clip has sound`() {
        val args = build(listOf(clip.copy(hasAudio = false)), listOf(sound))
        assertTrue("[aout]" in args)
        assertFalse("-an" in args)
    }

    @Test
    fun `no sound at all drops the track`() {
        val args = build(listOf(clip.copy(volume = 0f)))
        assertTrue("-an" in args)
        assertFalse("[aout]" in args)
    }

    @Test
    fun `transition starts where the first clip ends and keeps the length`() {
        val args = build(listOf(clip, clip.copy(transition = "fade", transitionMs = 600)))
        assertTrue("xfade=transition=fade:duration=0.600:offset=4.000[vjoin]" in args.graph())
        assertEquals("8.000", args[args.lastIndexOf("-t") + 1])
    }

    @Test
    fun `sound only export has no picture`() {
        val args = build(kind = ExportKind.M4A)
        assertFalse("[vout]" in args)
        assertFalse("-c:v" in args)
        assertTrue("[aout]" in args)
        assertFalse("[0:v:0]" in args.graph())
    }

    @Test
    fun `gif has no sound and picks its own colours`() {
        val args = build(kind = ExportKind.GIF)
        assertTrue("palettegen" in args.graph())
        assertFalse("[aout]" in args)
        assertFalse("anullsrc" in args.graph())
    }

    @Test
    fun `every label is used exactly once`() {
        val second = clip.copy(transition = "slideleft", transitionMs = 600, zoom = 2f)
        val layer = ProjectArgs.Layer("/b.mp4", 0, 1_000, 500, 10, 10, 200, 100)
        val text = ProjectArgs.Overlay("/t.png", 1, 2, 0, 900, 10, 10, TextMotion.RISE)
        for (kind in ExportKind.entries) {
            val args = build(listOf(clip, second, clip), listOf(sound), listOf(text), backdrop = Backdrop.BLUR, kind = kind, layers = listOf(layer), duck = true)
            val labels = Regex("\\[([a-z]+\\d*)]").findAll(args.graph()).map { it.groupValues[1] }.toList()
            labels.groupingBy { it }.eachCount().forEach { (name, count) ->
                val want = if (name == "vout" || name == "aout") 1 else 2
                assertEquals("$kind $name", want, count)
            }
        }
    }

    @Test
    fun `very slow clips chain tempo steps`() {
        assertEquals(listOf("atempo=0.5", "atempo=0.5"), ProjectArgs.tempo(0.25f))
        assertEquals(listOf("atempo=2"), ProjectArgs.tempo(2f))
    }

    @Test
    fun `the phone's encoder gets a bitrate, and the processor takes over when asked`() {
        val frame = FFmpegArgs.Frame(1920, 1080, 30.0)
        val chip = FFmpegArgs.videoCodecArgs(EncoderSettings(), frame = frame)
        assertTrue(chip.contains("h264_mediacodec"))
        assertTrue(chip[chip.indexOf("-b:v") + 1].removeSuffix("k").toInt() in 2_000..8_000)
        assertTrue("-crf" !in chip)

        val limited = FFmpegArgs.videoCodecArgs(EncoderSettings(targetBytes = 1, videoBitrateKbps = 900), frame = frame)
        assertTrue(limited.contains("900k"))

        val processor = FFmpegArgs.videoCodecArgs(EncoderSettings(speed = SpeedPreset.VERYFAST), frame = frame)
        assertTrue(processor.containsAll(listOf("libx264", "veryfast", "-crf")))
        assertTrue(FFmpegArgs.videoCodecArgs(EncoderSettings(), ExportKind.WEBM, frame).contains("libvpx-vp9"))
    }
}
