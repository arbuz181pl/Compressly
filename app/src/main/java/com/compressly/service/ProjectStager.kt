package com.compressly.service

import android.content.Context
import android.net.Uri
import com.compressly.data.MediaStoreWriter
import com.compressly.data.TextPainter
import com.compressly.domain.EditProject
import com.compressly.domain.EncoderSettings
import com.compressly.engine.ProjectArgs
import java.io.File
import kotlin.math.roundToInt

/** Copies a project's media into the cache and draws its texts, ready for FFmpeg. */
class ProjectStager(private val context: Context, private val writer: MediaStoreWriter) {

    data class Plan(
        val clips: List<ProjectArgs.Clip>,
        val sounds: List<ProjectArgs.Sound>,
        val overlays: List<ProjectArgs.Overlay>,
        val layers: List<ProjectArgs.Layer>,
        val width: Int,
        val height: Int,
    )

    /** [onFile] hears about each file as soon as it exists, so a failure can still clean up. */
    suspend fun stage(
        jobId: String,
        project: EditProject,
        settings: EncoderSettings,
        onFile: (File) -> Unit,
    ): Plan {
        val copies = mutableMapOf<Uri, String>()
        suspend fun path(uri: Uri, name: String): String = copies.getOrPut(uri) {
            writer.stageInput("${jobId}_${copies.size}", uri, name).also(onFile).absolutePath
        }

        val total = project.durationMs
        val (width, height) = project.outputSize(settings)

        val clips = project.clips.mapIndexed { index, clip ->
            ProjectArgs.Clip(
                path = path(clip.video.uri, clip.video.displayName),
                startMs = clip.trim.startMs,
                lengthMs = clip.trim.durationMs,
                speed = clip.speed,
                volume = clip.volume,
                quarterTurns = clip.quarterTurns,
                mirrored = clip.mirrored,
                hasAudio = clip.video.hasAudio,
                zoom = clip.zoom,
                panX = clip.panX,
                panY = clip.panY,
                smooth = clip.smooth,
                transition = clip.transition.ffmpeg,
                transitionMs = project.transitionMs(index),
            )
        }
        val shown = project.layers.filter { it.endMs(total) > it.startMs }
        val layers = shown.map { layer ->
            // Even sides, because the picture is stored with half-size colour.
            val w = (layer.size * width / 2).roundToInt().coerceAtLeast(1) * 2
            val h = (w / layer.ratio / 2).roundToInt().coerceAtLeast(1) * 2
            ProjectArgs.Layer(
                path = path(layer.video.uri, layer.video.displayName),
                sourceStartMs = layer.trim.startMs,
                lengthMs = layer.endMs(total) - layer.startMs,
                atMs = layer.startMs,
                x = (layer.x * width - w / 2f).roundToInt(),
                y = (layer.y * height - h / 2f).roundToInt(),
                width = w,
                height = h,
            )
        }
        val layerSounds = shown.filter { it.video.hasAudio && it.volume > 0f }.map { layer ->
            val length = layer.endMs(total) - layer.startMs
            ProjectArgs.Sound(
                path(layer.video.uri, layer.video.displayName), layer.trim.startMs, length, layer.startMs,
                length, layer.volume, fadeIn = false, fadeOut = false, loop = false, voice = true,
            )
        }
        val sounds = layerSounds + project.sounds
            .filter { it.volume > 0f && it.lengthMs(total) > 0 }
            .map { sound ->
                ProjectArgs.Sound(
                    path = path(sound.uri, sound.name),
                    sourceStartMs = sound.trim.startMs,
                    sourceLengthMs = sound.trim.durationMs,
                    atMs = sound.startMs,
                    lengthMs = sound.lengthMs(total),
                    volume = sound.volume,
                    fadeIn = sound.fadeIn,
                    fadeOut = sound.fadeOut,
                    loop = sound.loop,
                    voice = sound.voice,
                )
            }
        val overlays = project.texts.filter { it.text.isNotBlank() }.mapIndexed { index, text ->
            val picture = TextPainter.draw(context, text, width, height)
            val file = File(writer.workDir, "text_${jobId}_$index.png")
            file.outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            onFile(file)
            ProjectArgs.Overlay(
                path = file.absolutePath,
                x = (text.x * width - picture.width / 2f).roundToInt(),
                y = (text.y * height - picture.height / 2f).roundToInt(),
                startMs = text.startMs,
                endMs = text.endMs,
                width = picture.width,
                height = picture.height,
                motion = text.motion,
            )
        }
        return Plan(clips, sounds, overlays, layers, width, height)
    }
}
