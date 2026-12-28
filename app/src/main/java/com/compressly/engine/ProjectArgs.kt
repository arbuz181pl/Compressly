package com.compressly.engine

import com.compressly.domain.TextMotion
import com.compressly.domain.ExportKind
import com.compressly.domain.Backdrop
import com.compressly.domain.ColorAdjust
import com.compressly.domain.EncoderSettings
import java.util.Locale
import kotlin.math.abs

/**
 * Builds the FFmpeg call for a studio project: every clip is brought to the same size, frame
 * rate and sound format, joined, coloured, and then text pictures and extra sounds are laid
 * over the result. Only works on file paths and numbers, so it can be unit tested.
 */
object ProjectArgs {

    data class Clip(
        val path: String,
        val startMs: Long,
        /** Length in the source file, before the speed change. */
        val lengthMs: Long,
        val speed: Float,
        val volume: Float,
        val quarterTurns: Int,
        val mirrored: Boolean,
        val hasAudio: Boolean,
        val zoom: Float = 1f,
        val panX: Float = 0f,
        val panY: Float = 0f,
        val smooth: Boolean = false,
        /** xfade name of the transition from the clip before, if any. */
        val transition: String? = null,
        val transitionMs: Long = 0L,
    ) {
        val outMs: Long get() = Math.round(lengthMs / speed.toDouble())
    }

    data class Sound(
        val path: String,
        val sourceStartMs: Long,
        val sourceLengthMs: Long,
        val atMs: Long,
        val lengthMs: Long,
        val volume: Float,
        val fadeIn: Boolean,
        val fadeOut: Boolean,
        val loop: Boolean,
        val voice: Boolean = false,
    )

    /** A video playing on top of the clips. Its sound is passed as a [Sound]. */
    data class Layer(
        val path: String,
        val sourceStartMs: Long,
        val lengthMs: Long,
        val atMs: Long,
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int,
    )

    /** A transparent picture shown at x/y between two times. */
    data class Overlay(
        val path: String,
        val x: Int,
        val y: Int,
        val startMs: Long,
        val endMs: Long,
        val width: Int = 0,
        val height: Int = 0,
        val motion: TextMotion = TextMotion.NONE,
    )

    const val FADE_MS = 800L
    const val MOTION_MS = 350L

    /**
     * Everything is mixed and saved as BT.709. FFmpeg would otherwise turn RGB pictures and
     * colour changes into BT.601, and yellows and greens would drift.
     */
    private const val TO_709 = "out_color_matrix=bt709:out_range=tv"

    /** The finished frames must also say so, or some players refuse the file. */
    private const val COLOUR_TAG = "setparams=colorspace=bt709:range=tv"

    /** Lens angle at full strength; brightness falls with its cosine to the fourth. */
    const val VIGNETTE_ANGLE = 0.8f

    /** Longer GIFs get huge, and choosing their colours needs every frame in memory. */
    const val MAX_GIF_MS = 15_000L
    private const val GIF_WIDTH = 480
    private const val GIF_FPS = 12

    fun build(
        clips: List<Clip>,
        sounds: List<Sound>,
        overlays: List<Overlay>,
        width: Int,
        height: Int,
        fps: Double,
        backdrop: Backdrop,
        adjust: ColorAdjust,
        fadeIn: Boolean,
        fadeOut: Boolean,
        settings: EncoderSettings,
        outputPath: String,
        kind: ExportKind = ExportKind.MP4,
        layers: List<Layer> = emptyList(),
        vignette: Float = 0f,
        duck: Boolean = false,
    ): Array<String> {
        require(clips.isNotEmpty()) { "A project needs at least one clip" }
        val args = mutableListOf("-hide_banner", "-nostdin", "-loglevel", "error", "-y")
        val graph = mutableListOf<String>()
        val totalMs = clips.sumOf { it.outMs }
        val anySound = sounds.isNotEmpty() || clips.any { it.hasAudio && it.volume > 0f }
        val withAudio = kind != ExportKind.GIF && anySound && (settings.keepAudio || kind.isSound)
        val withVideo = !kind.isSound
        val rate = num(settings.fpsCap?.let { minOf(it.toDouble(), fps) } ?: fps)

        clips.forEachIndexed { i, clip ->
            args += listOf("-ss", sec(clip.startMs), "-t", sec(clip.lengthMs), "-i", clip.path)
            if (withVideo) graph += videoChain(i, clip, width, height, rate, backdrop)
            if (withAudio) graph += audioChain(i, clip)
        }
        if (withVideo) graph += joinVideo(clips, rate)
        if (withAudio) {
            graph += clips.indices.joinToString("") { "[a$it]" } + "concat=n=${clips.size}:v=0:a=1[ajoin]"
        }

        var video = "vjoin"
        if (withVideo && !adjust.isNeutral) {
            graph += "[$video]${colorChain(adjust).joinToString(",")}[vcolor]"
            video = "vcolor"
        }

        if (withVideo && vignette > 0f) {
            graph += "[$video]vignette=angle=${num(vignette * VIGNETTE_ANGLE.toDouble())}[vdark]"
            video = "vdark"
        }

        var input = clips.size
        if (withVideo) layers.forEachIndexed { i, layer ->
            args += listOf("-ss", sec(layer.sourceStartMs), "-t", sec(layer.lengthMs), "-i", layer.path)
            graph += "[$input:v:0]setpts=PTS-STARTPTS+${sec(layer.atMs)}/TB," +
                "scale=${layer.width}:${layer.height}:$TO_709,setsar=1,format=yuv420p[layer$i]"
            graph += "[$video][layer$i]overlay=${layer.x}:${layer.y}:eof_action=pass:" +
                "enable='between(t,${sec(layer.atMs)},${sec(layer.atMs + layer.lengthMs)})'[vlayer$i]"
            video = "vlayer$i"
            input++
        }
        if (withVideo) overlays.forEachIndexed { i, overlay ->
            val shown = "enable='between(t,${sec(overlay.startMs)},${sec(overlay.endMs)})'"
            if (overlay.motion == TextMotion.NONE) {
                args += listOf("-i", overlay.path)
                graph += "[$input:v:0]scale=$TO_709,format=yuva420p[text$i]"
                graph += "[$video][text$i]overlay=${overlay.x}:${overlay.y}:$shown[vtext$i]"
            } else {
                val length = sec(overlay.endMs - overlay.startMs)
                args += listOf("-loop", "1", "-framerate", rate, "-t", length, "-i", overlay.path)
                graph += "[$input:v:0]${motionChain(overlay)},scale=$TO_709,format=yuva420p[text$i]"
                graph += "[$video][text$i]overlay=${motionPlace(overlay, height)}:eof_action=pass:$shown[vtext$i]"
            }
            video = "vtext$i"
            input++
        }

        val fades = buildList {
            if (fadeIn) add("fade=t=in:st=0:d=${sec(FADE_MS)}")
            if (fadeOut) add("fade=t=out:st=${sec((totalMs - FADE_MS).coerceAtLeast(0))}:d=${sec(FADE_MS)}")
        }
        if (kind == ExportKind.GIF) {
            val small = "fps=$GIF_FPS,scale='min($GIF_WIDTH\\,iw)':-2:flags=lanczos"
            graph += "[$video]${(fades + small).joinToString(",")},split[gifa][gifb]"
            graph += "[gifa]palettegen[palette]"
            graph += "[gifb][palette]paletteuse=dither=bayer:bayer_scale=4[vout]"
        } else if (withVideo) {
            graph += "[$video]${(fades + "scale=$TO_709" + "format=yuv420p" + COLOUR_TAG).joinToString(",")}[vout]"
        }

        if (withAudio) {
            val main = mutableListOf("[ajoin]")
            val music = mutableListOf<String>()
            sounds.forEachIndexed { i, sound ->
                val read = if (sound.loop) sound.sourceLengthMs else sound.lengthMs
                args += listOf("-ss", sec(sound.sourceStartMs), "-t", sec(read))
                args += listOf("-i", sound.path)
                graph += soundChain(input, i, sound)
                if (duck && !sound.voice) music += "[s$i]" else main += "[s$i]"
                input++
            }
            fun blend(pads: List<String>) =
                pads.joinToString("") + "amix=inputs=${pads.size}:duration=first:dropout_transition=0:normalize=0"
            val mix = if (music.isEmpty()) main else {
                // The clips and voices steer a compressor on the music, so it steps back for them.
                val speech = if (main.size > 1) blend(main) else "[ajoin]anull"
                graph += "$speech,asplit=2[speech][key]"
                graph += (if (music.size > 1) blend(music).replace("duration=first", "duration=longest") else music.first() + "anull") + "[music]"
                graph += "[music][key]sidechaincompress=threshold=0.02:ratio=10:attack=40:release=700[ducked]"
                mutableListOf("[speech]", "[ducked]")
            }
            val tail = buildList {
                if (mix.size > 1) add("amix=inputs=${mix.size}:duration=first:dropout_transition=0:normalize=0")
                if (fadeIn) add("afade=t=in:st=0:d=${sec(FADE_MS)}")
                if (fadeOut) add("afade=t=out:st=${sec((totalMs - FADE_MS).coerceAtLeast(0))}:d=${sec(FADE_MS)}")
                // Stops loud mixes from crackling.
                add("alimiter=limit=0.97:level=0")
            }
            graph += mix.joinToString("") + tail.joinToString(",") + "[aout]"
        }

        args += listOf("-filter_complex", graph.joinToString(";"))
        if (withVideo) args += listOf("-map", "[vout]")
        if (withAudio) args += listOf("-map", "[aout]")
        if (kind.isVideo) args += FFmpegArgs.videoCodecArgs(
            settings.copy(fpsCap = null), kind, FFmpegArgs.Frame(width, height, rate.toDouble()),
        )
        if (kind != ExportKind.GIF) args += FFmpegArgs.audioArgs(settings.copy(keepAudio = withAudio), withAudio, kind)
        args += listOf("-t", sec(totalMs))
        args += FFmpegArgs.containerArgs(kind)
        args += outputPath
        return args.toTypedArray()
    }

    private fun videoChain(i: Int, clip: Clip, w: Int, h: Int, rate: String, backdrop: Backdrop): String {
        val turn = buildList {
            add("setpts=(PTS-STARTPTS)/${num(clip.speed.toDouble())}")
            if (clip.mirrored) add("hflip")
            when (clip.quarterTurns.mod(4)) {
                1 -> add("transpose=clock")
                2 -> { add("hflip"); add("vflip") }
                3 -> add("transpose=cclock")
            }
        }.joinToString(",")
        val place = buildList {
            val side = if (backdrop == Backdrop.CROP) "increase" else "decrease"
            add("scale=$w:$h:force_original_aspect_ratio=$side:$TO_709")
            if (clip.zoom > 1f) {
                val z = num(clip.zoom / 2.0)
                add("scale=trunc(iw*$z)*2:trunc(ih*$z)*2")
            }
            if (clip.zoom > 1f || backdrop == Backdrop.CROP) {
                // Moving the picture right shows more of its left side.
                val x = num((1.0 - clip.panX) / 2)
                val y = num((1.0 - clip.panY) / 2)
                add("crop=min(iw\\,$w):min(ih\\,$h):(iw-ow)*$x:(ih-oh)*$y")
            }
        }.joinToString(",")
        // Slow motion repeats frames; blending them in between hides the steps.
        val blend = if (clip.smooth && clip.speed < 1f) "minterpolate=fps=$rate:mi_mode=blend," else ""
        val finish = "setsar=1,${blend}fps=$rate,format=yuv420p"
        if (backdrop != Backdrop.BLUR) {
            return "[$i:v:0]$turn,$place,pad=$w:$h:(ow-iw)/2:(oh-ih)/2:black,$finish[v$i]"
        }
        // Blurring a tiny copy and stretching it is fast and just as soft.
        val tinyW = (w / 24 * 2).coerceAtLeast(8)
        val tinyH = (h / 24 * 2).coerceAtLeast(8)
        return "[$i:v:0]$turn,split[back$i][front$i];" +
            "[back$i]scale=$tinyW:$tinyH:force_original_aspect_ratio=increase:$TO_709,crop=$tinyW:$tinyH," +
            "gblur=sigma=3,scale=$w:$h:flags=bicubic,setsar=1[soft$i];" +
            "[front$i]$place,setsar=1[sharp$i];" +
            "[soft$i][sharp$i]overlay=(W-w)/2:(H-h)/2,$finish[v$i]"
    }

    /**
     * Joins the clips. For a transition the clip before is held on its last picture, so xfade
     * has something to blend from without eating into either clip.
     */
    private fun joinVideo(clips: List<Clip>, rate: String): String {
        if (clips.none { it.transition != null && it.transitionMs > 0 }) {
            return clips.indices.joinToString("") { "[v$it]" } + "concat=n=${clips.size}:v=1:a=0[vjoin]"
        }
        val steps = mutableListOf<String>()
        var last = "v0"
        var at = clips.first().outMs
        clips.drop(1).forEachIndexed { index, clip ->
            val i = index + 1
            val next = if (i == clips.lastIndex) "vjoin" else "j$i"
            if (clip.transition == null || clip.transitionMs <= 0) {
                steps += "[$last][v$i]concat=n=2:v=1:a=0[$next]"
            } else {
                val length = sec(clip.transitionMs)
                val hold = sec(clip.transitionMs + 200)
                steps += "[$last]tpad=stop_mode=clone:stop_duration=$hold,fps=$rate,settb=AVTB[hold$i]"
                steps += "[v$i]settb=AVTB[in$i]"
                steps += "[hold$i][in$i]xfade=transition=${clip.transition}:duration=$length:offset=${sec(at)}[$next]"
            }
            last = next
            at += clip.outMs
        }
        return steps.joinToString(";")
    }

    private fun motionChain(o: Overlay): String {
        val length = o.endMs - o.startMs
        val fade = minOf(MOTION_MS, length / 3)
        return buildList {
            add("format=rgba")
            add("fade=t=in:st=0:d=${sec(fade)}:alpha=1")
            add("fade=t=out:st=${sec(length - fade)}:d=${sec(fade)}:alpha=1")
            if (o.motion == TextMotion.POP) {
                val grow = "min(1\\,0.6+0.4*t/${sec(fade)})"
                add("scale=w='max(2\\,iw*$grow)':h='max(2\\,ih*$grow)':eval=frame")
            }
            add("setpts=PTS-STARTPTS+${sec(o.startMs)}/TB")
        }.joinToString(",")
    }

    private fun motionPlace(o: Overlay, height: Int): String = when (o.motion) {
        TextMotion.POP -> "x=${o.x + o.width / 2}-w/2:y=${o.y + o.height / 2}-h/2"
        TextMotion.RISE -> {
            val rise = num(height * RISE_SHARE.toDouble())
            val fade = sec(minOf(MOTION_MS, (o.endMs - o.startMs) / 3))
            "x=${o.x}:y='${o.y}+$rise*max(0\\,1-(t-${sec(o.startMs)})/$fade)'"
        }
        else -> "x=${o.x}:y=${o.y}"
    }

    /** How far a rising text travels, as a share of the picture's height. */
    const val RISE_SHARE = 0.08f

    private fun audioChain(i: Int, clip: Clip): String {
        val length = sec(clip.outMs)
        val shape = "aresample=44100,aformat=sample_fmts=fltp:channel_layouts=stereo"
        if (!clip.hasAudio || clip.volume <= 0f) {
            return "anullsrc=r=44100:cl=stereo,atrim=duration=$length,$shape[a$i]"
        }
        val chain = buildList {
            add("asetpts=PTS-STARTPTS")
            if (abs(clip.speed - 1f) > 0.001f) addAll(tempo(clip.speed))
            if (abs(clip.volume - 1f) > 0.001f) add("volume=${num(clip.volume.toDouble())}")
            add(shape)
            // Sound tracks are often a hair shorter than the picture; padding keeps sync.
            add("apad")
            add("atrim=duration=$length")
        }
        return "[$i:a:0]${chain.joinToString(",")}[a$i]"
    }

    private fun soundChain(input: Int, i: Int, sound: Sound): String {
        val chain = buildList {
            add("aresample=44100")
            add("aformat=sample_fmts=fltp:channel_layouts=stereo")
            if (sound.loop) {
                add("aloop=loop=-1:size=${sound.sourceLengthMs * 44_100 / 1000}")
                add("atrim=duration=${sec(sound.lengthMs)}")
            }
            add("asetpts=PTS-STARTPTS")
            if (abs(sound.volume - 1f) > 0.001f) add("volume=${num(sound.volume.toDouble())}")
            val fade = minOf(SOUND_FADE_MS, sound.lengthMs / 2)
            if (sound.fadeIn) add("afade=t=in:st=0:d=${sec(fade)}")
            if (sound.fadeOut) add("afade=t=out:st=${sec(sound.lengthMs - fade)}:d=${sec(fade)}")
            if (sound.atMs > 0) add("adelay=${sound.atMs}:all=1")
        }
        return "[$input:a:0]${chain.joinToString(",")}[s$i]"
    }

    /** atempo takes 0.5 and up, so slower speeds are reached in steps. */
    fun tempo(speed: Float): List<String> = buildList {
        var left = speed.toDouble()
        while (left < 0.5) {
            add("atempo=0.5")
            left /= 0.5
        }
        add("atempo=${num(left)}")
    }

    private fun colorChain(adjust: ColorAdjust): List<String> {
        val m = adjust.matrix()
        fun c(i: Int) = num(m[i].toDouble().coerceIn(-2.0, 2.0))
        val offset = num(m[9] * 255.0)
        return listOf(
            "format=gbrp",
            "colorchannelmixer=rr=${c(0)}:rg=${c(1)}:rb=${c(2)}:gr=${c(3)}:gg=${c(4)}:gb=${c(5)}:" +
                "br=${c(6)}:bg=${c(7)}:bb=${c(8)}",
            "lutrgb=r=clip(val+($offset)\\,0\\,255):g=clip(val+($offset)\\,0\\,255):b=clip(val+($offset)\\,0\\,255)",
        )
    }

    const val SOUND_FADE_MS = 1500L

    private fun sec(ms: Long): String = String.format(Locale.ROOT, "%.3f", ms / 1000.0)

    private fun num(value: Double): String =
        String.format(Locale.ROOT, "%.4f", value).trimEnd('0').trimEnd('.')
}
