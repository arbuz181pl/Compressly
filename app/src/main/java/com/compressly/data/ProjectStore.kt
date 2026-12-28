package com.compressly.data

import com.compressly.domain.LayerItem
import android.content.Context
import android.net.Uri
import com.compressly.domain.Backdrop
import com.compressly.domain.CanvasShape
import com.compressly.domain.ClipItem
import com.compressly.domain.ColorAdjust
import com.compressly.domain.EditProject
import com.compressly.domain.SoundItem
import com.compressly.domain.TextItem
import com.compressly.domain.TextMotion
import com.compressly.domain.Transition
import com.compressly.domain.TrimRange
import com.compressly.domain.VideoInfo
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A saved edit as the home screen lists it. */
data class SavedEdit(
    val id: String,
    val name: String,
    val durationMs: Long,
    val poster: Uri,
    val changedAt: Long,
)

/** Keeps every studio project, one small JSON file each. The media itself is not copied. */
class ProjectStore(context: Context) {

    private val dir = File(context.filesDir, "projects").apply { mkdirs() }

    private fun file(id: String) = File(dir, "$id.json")

    fun list(): List<SavedEdit> = dir.listFiles { f -> f.extension == "json" }.orEmpty().mapNotNull { f ->
        runCatching {
            val o = JSONObject(f.readText())
            val project = read(o)
            SavedEdit(
                id = f.nameWithoutExtension,
                name = o.getString("name"),
                durationMs = project.durationMs,
                poster = project.clips.first().video.uri,
                changedAt = f.lastModified(),
            )
        }.getOrNull()
    }.sortedByDescending { it.changedAt }

    fun delete(id: String) {
        file(id).delete()
    }

    fun save(id: String, name: String, project: EditProject) {
        val temp = File(dir, "$id.tmp")
        temp.writeText(write(project).put("name", name).toString())
        temp.renameTo(file(id))
    }

    fun load(id: String): Pair<String, EditProject>? = runCatching {
        val o = JSONObject(file(id).readText())
        o.getString("name") to read(o)
    }.getOrNull()

    /** Every file any saved edit points at. */
    fun usedUris(): Set<Uri> = dir.listFiles { f -> f.extension == "json" }.orEmpty().flatMap { f ->
        val project = runCatching { read(JSONObject(f.readText())) }.getOrNull()
        project?.clips.orEmpty().map { it.video.uri } + project?.layers.orEmpty().map { it.video.uri } +
            project?.sounds.orEmpty().map { it.uri }
    }.toSet()

    private fun write(p: EditProject) = JSONObject()
        .put("shape", p.shape.name).put("backdrop", p.backdrop.name)
        .put("vignette", p.vignette.toDouble()).put("duck", p.duck)
        .put("fadeIn", p.fadeIn).put("fadeOut", p.fadeOut)
        .put(
            "adjust",
            JSONObject().put("b", p.adjust.brightness.toDouble()).put("c", p.adjust.contrast.toDouble())
                .put("s", p.adjust.saturation.toDouble()).put("w", p.adjust.warmth.toDouble()),
        )
        .put("layers", JSONArray(p.layers.map { l ->
            JSONObject().put("video", video(l.video)).put("from", l.trim.startMs).put("to", l.trim.endMs)
                .put("at", l.startMs).put("vol", l.volume.toDouble())
                .put("x", l.x.toDouble()).put("y", l.y.toDouble()).put("size", l.size.toDouble())
        }))
        .put("clips", JSONArray(p.clips.map { c ->
            video(c.video).put("from", c.trim.startMs).put("to", c.trim.endMs)
                .put("speed", c.speed.toDouble()).put("vol", c.volume.toDouble())
                .put("turns", c.quarterTurns).put("mirror", c.mirrored)
                .put("zoom", c.zoom.toDouble()).put("panX", c.panX.toDouble()).put("panY", c.panY.toDouble())
                .put("transition", c.transition.name).put("smooth", c.smooth)
        }))
        .put("sounds", JSONArray(p.sounds.map { s ->
            JSONObject().put("uri", s.uri.toString()).put("name", s.name).put("ms", s.sourceDurationMs)
                .put("from", s.trim.startMs).put("to", s.trim.endMs).put("at", s.startMs)
                .put("voice", s.voice)
                .put("vol", s.volume.toDouble()).put("in", s.fadeIn).put("out", s.fadeOut).put("loop", s.loop)
        }))
        .put("texts", JSONArray(p.texts.map { t ->
            JSONObject().put("text", t.text).put("from", t.startMs).put("to", t.endMs)
                .put("x", t.x.toDouble()).put("y", t.y.toDouble()).put("size", t.size.toDouble())
                .put("color", t.color).put("box", t.boxed).put("motion", t.motion.name)
        }))

    private fun video(v: VideoInfo) = JSONObject().put("uri", v.uri.toString()).put("name", v.displayName)
        .put("ms", v.durationMs).put("bytes", v.sizeBytes)
        .put("w", v.width).put("h", v.height).put("audio", v.hasAudio)

    private fun readVideo(v: JSONObject) = VideoInfo(
        uri = Uri.parse(v.getString("uri")), displayName = v.getString("name"),
        durationMs = v.getLong("ms"), sizeBytes = v.getLong("bytes"),
        width = v.getInt("w"), height = v.getInt("h"),
        hasAudio = v.getBoolean("audio"), dateAddedSeconds = 0L,
    )

    private fun read(o: JSONObject): EditProject {
        val a = o.getJSONObject("adjust")
        return EditProject(
            clips = o.getJSONArray("clips").items { c ->
                ClipItem(
                    video = readVideo(c),
                    trim = TrimRange(c.getLong("from"), c.getLong("to")),
                    speed = c.float("speed"), volume = c.float("vol"),
                    quarterTurns = c.getInt("turns"), mirrored = c.getBoolean("mirror"),
                    zoom = c.float("zoom"), panX = c.float("panX"), panY = c.float("panY"),
                    smooth = c.optBoolean("smooth"),
                    transition = Transition.valueOf(c.getString("transition")),
                )
            },
            sounds = o.getJSONArray("sounds").items { s ->
                SoundItem(
                    uri = Uri.parse(s.getString("uri")), name = s.getString("name"),
                    sourceDurationMs = s.getLong("ms"),
                    trim = TrimRange(s.getLong("from"), s.getLong("to")), startMs = s.getLong("at"),
                    volume = s.float("vol"), fadeIn = s.getBoolean("in"), fadeOut = s.getBoolean("out"),
                    loop = s.getBoolean("loop"), voice = s.optBoolean("voice"),
                )
            },
            texts = o.getJSONArray("texts").items { t ->
                TextItem(
                    text = t.getString("text"), startMs = t.getLong("from"), endMs = t.getLong("to"),
                    x = t.float("x"), y = t.float("y"), size = t.float("size"),
                    color = t.getInt("color"), boxed = t.getBoolean("box"),
                    motion = TextMotion.valueOf(t.getString("motion")),
                )
            },
            layers = (o.optJSONArray("layers") ?: JSONArray()).items { l ->
                LayerItem(
                    video = readVideo(l.getJSONObject("video")),
                    trim = TrimRange(l.getLong("from"), l.getLong("to")), startMs = l.getLong("at"),
                    volume = l.float("vol"), x = l.float("x"), y = l.float("y"), size = l.float("size"),
                )
            },
            vignette = o.optDouble("vignette", 0.0).toFloat(), duck = o.optBoolean("duck"),
            shape = CanvasShape.valueOf(o.getString("shape")), backdrop = Backdrop.valueOf(o.getString("backdrop")),
            adjust = ColorAdjust(a.float("b"), a.float("c"), a.float("s"), a.float("w")),
            fadeIn = o.getBoolean("fadeIn"), fadeOut = o.getBoolean("fadeOut"),
        )
    }

    private fun JSONObject.float(key: String) = getDouble(key).toFloat()

    private inline fun <T> JSONArray.items(block: (JSONObject) -> T): List<T> =
        (0 until length()).map { block(getJSONObject(it)) }
}
