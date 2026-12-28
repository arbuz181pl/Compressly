package com.compressly.ui.studio

import kotlin.math.pow
import kotlin.math.cos
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import com.compressly.domain.LayerItem
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import kotlin.math.hypot
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.gestures.detectTransformGestures
import com.compressly.data.MediaReader
import com.compressly.domain.Transition
import com.compressly.domain.TextMotion
import com.compressly.domain.Backdrop
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.os.SystemClock
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import com.compressly.data.TextPainter
import com.compressly.domain.ClipItem
import com.compressly.domain.ColorAdjust
import com.compressly.domain.EditProject
import com.compressly.domain.SoundItem
import com.compressly.domain.SoundSync
import com.compressly.domain.TextItem
import com.compressly.engine.ProjectArgs
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private const val TICK_MS = 33L

/** Sounds and layers get ready this long before they start. */
private const val READY_MS = 1500L

/** A shorter pause of the picture, as at a cut, does not interrupt the sounds. */
private const val HICCUP_MS = 400L

/** Plays the project as it will be exported: clips, colours, texts and extra sounds. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun StudioPreview(
    state: StudioState,
    onPosition: (Long) -> Unit,
    onPlaying: (Boolean) -> Unit,
    onSelect: (String) -> Unit,
    onMoveText: (id: String, dx: Float, dy: Float) -> Unit,
    onMoveLayer: (id: String, dx: Float, dy: Float) -> Unit,
    onMoveEnd: () -> Unit,
    onFrameClip: (zoom: Float, dx: Float, dy: Float) -> Unit,
    onFailure: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val project = state.project
    val liveProject by rememberUpdatedState(project)
    val livePlayhead by rememberUpdatedState(state.playheadMs)
    val livePlaying by rememberUpdatedState(state.playing)
    // Otherwise the microphone would record the video too.
    val liveMuted by rememberUpdatedState(state.recording)
    val liveOnFrame by rememberUpdatedState(onFrameClip)
    val liveOnPlaying by rememberUpdatedState(onPlaying)
    val liveOnFailure by rememberUpdatedState(onFailure)

    val player = remember {
        ExoPlayer.Builder(context).build().apply { setSeekParameters(SeekParameters.EXACT) }
    }
    var shownIndex by remember { mutableStateOf(0) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                shownIndex = player.currentMediaItemIndex
                player.applyClip(liveProject.clips.getOrNull(player.currentMediaItemIndex), liveMuted)
            }

            override fun onPlayerError(error: PlaybackException) {
                liveOnPlaying(false)
                liveOnFailure()
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { liveOnPlaying(false) }

    fun seekTo(ms: Long) {
        val p = liveProject
        if (p.clips.isEmpty()) return
        val index = p.indexAt(ms)
        val clip = p.clips[index]
        val inside = ((ms - p.startOf(index)) * clip.speed).roundToLong()
            .coerceIn(0L, (clip.trim.durationMs - 1).coerceAtLeast(0L))
        player.seekTo(index, inside)
        shownIndex = index
        player.applyClip(clip, liveMuted)
    }

    // Only a new cut needs a new playlist; speed and volume are applied to the running one.
    val cuts = project.clips.map { Triple(it.video.uri, it.trim, it.id) }
    LaunchedEffect(cuts) {
        // Dragging a handle changes the cut many times a second.
        if (player.mediaItemCount > 0) delay(120)
        player.setMediaItems(
            project.clips.map { clip ->
                MediaItem.Builder().setUri(clip.video.uri).setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(clip.trim.startMs)
                        .setEndPositionMs(clip.trim.endMs)
                        .build(),
                ).build()
            },
        )
        seekTo(livePlayhead)
        player.prepare()
        player.playWhenReady = livePlaying
    }
    LaunchedEffect(project.clips.map { it.speed to it.volume }, state.recording) {
        player.applyClip(project.clips.getOrNull(player.currentMediaItemIndex), state.recording)
    }

    val stills = remember { Stills(MediaReader(context)) }
    LaunchedEffect(project.clips, project.backdrop) { stills.load(project) }

    val sounds = remember { SoundPlayers(context) }
    DisposableEffect(Unit) { onDispose { sounds.release() } }

    LaunchedEffect(state.playheadMs) {
        if (!livePlaying) seekTo(state.playheadMs)
    }

    LaunchedEffect(state.playing) {
        if (!state.playing) {
            player.pause()
            sounds.pause()
            return@LaunchedEffect
        }
        if (player.playerError != null) player.prepare()
        seekTo(livePlayhead)
        // Buffered first, so the sounds start together with the picture.
        sounds.sync(liveProject, livePlayhead, playing = false)
        player.play()
        var lastReady = SystemClock.elapsedRealtime()
        while (true) {
            val p = liveProject
            if (player.playbackState == Player.STATE_ENDED) {
                onPosition(p.durationMs)
                liveOnPlaying(false)
                break
            }
            if (player.playbackState == Player.STATE_READY) {
                val index = player.currentMediaItemIndex.coerceIn(0, p.clips.lastIndex)
                val now = p.startOf(index) + (player.currentPosition / p.clips[index].speed).roundToLong()
                onPosition(now)
                lastReady = SystemClock.elapsedRealtime()
                if (liveMuted) sounds.pause() else sounds.sync(p, now)
            } else if (SystemClock.elapsedRealtime() - lastReady > HICCUP_MS) {
                sounds.pause()
            }
            delay(TICK_MS)
        }
    }

    Box(modifier, contentAlignment = Alignment.Center) {
        BoxWithConstraints(
            Modifier
                .aspectRatio(project.ratio, matchHeightConstraintsFirst = project.ratio < 1.4f)
                .background(Color.Black)
                .clipToBounds()
                .pointerInput(Unit) { detectTapGestures { liveOnPlaying(!livePlaying) } }
                .then(
                    if (state.clip == null || state.playing) Modifier
                    else Modifier.pointerInput(state.selectedId) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            liveOnFrame(zoom, pan.x / size.width, pan.y / size.height)
                        }
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            val frame = this
            val index = shownIndex.coerceIn(0, max(0, project.clips.lastIndex))
            val clip = project.clips.getOrNull(index)
            val before = project.clips.getOrNull(index - 1)
            val length = project.transitionMs(index)
            val since = state.playheadMs - project.startOf(index)
            // 0 at the cut, 1 when the new clip has taken over.
            val turn = if (length > 0 && since in 0 until length) since / length.toFloat() else 1f
            val kind = if (turn < 1f) clip?.transition ?: Transition.NONE else Transition.NONE
            val colors = remember(project.adjust) {
                project.adjust.values()?.let { ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(it)) }
            }
            if (clip != null) {
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        if (kind == Transition.SLIDE) translationX = size.width * (1f - turn)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    if (project.backdrop == Backdrop.BLUR) SoftBackdrop(clip, stills, colors)
                    frame.Placed(clip, project.backdrop) { fit ->
                        AndroidView(
                            factory = { ctx ->
                                TextureView(ctx).apply {
                                    isOpaque = false
                                    player.setVideoTextureView(this)
                                }
                            },
                            update = { it.setLayerPaint(project.adjust.paint()) },
                            modifier = fit,
                        )
                    }
                }
            }
            if (kind != Transition.NONE && before != null) {
                Box(Modifier.fillMaxSize().leaving(kind, turn), contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxSize().background(Color.Black))
                    if (project.backdrop == Backdrop.BLUR) SoftBackdrop(before, stills, colors)
                    stills.last(before)?.let { picture ->
                        frame.Placed(before, project.backdrop) { fit ->
                            Image(picture, null, fit, contentScale = ContentScale.FillBounds, colorFilter = colors)
                        }
                    }
                }
                val veil = 1f - abs(turn * 2f - 1f)
                if (kind == Transition.BLACK) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = veil)))
                if (kind == Transition.WHITE) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = veil)))
            }

            val density = LocalDensity.current
            val w = with(density) { maxWidth.roundToPx() }
            val h = with(density) { maxHeight.roundToPx() }
            if (project.vignette > 0f) Box(Modifier.fillMaxSize().vignette(project.vignette))
            project.layers.forEach { layer ->
                val end = layer.endMs(project.durationMs)
                // Composed a little early, so the player is ready when its turn comes.
                if (state.playheadMs in layer.startMs - READY_MS..end) {
                    key(layer.id) {
                        LayerView(layer, state, w, h, onSelect, onMoveLayer, onMoveEnd)
                    }
                }
            }
            project.texts.forEach { text ->
                if (state.playheadMs in text.startMs..text.endMs || text.id == state.selectedId && !state.playing) {
                    key(text.id) {
                        Caption(text, w, h, text.id == state.selectedId, state.playheadMs.takeIf { state.playing }, onSelect, onMoveText, onMoveEnd)
                    }
                }
            }

            val dark = fadeAmount(project, state.playheadMs)
            if (dark > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = dark)))
        }
    }
}

@Composable
private fun Caption(
    text: TextItem,
    w: Int,
    h: Int,
    selected: Boolean,
    /** Where playback is; null while paused, when the text is shown at rest. */
    now: Long?,
    onSelect: (String) -> Unit,
    onMove: (String, Float, Float) -> Unit,
    onMoveEnd: () -> Unit,
) {
    val context = LocalContext.current
    val picture = remember(text.text, text.size, text.color, text.boxed, w, h) {
        if (text.text.isBlank() || w < 2 || h < 2) null
        else TextPainter.draw(context, text, w, h).asImageBitmap()
    } ?: return
    val live by rememberUpdatedState(selected)
    Image(
        bitmap = picture,
        contentDescription = text.text,
        modifier = Modifier
            .offset { IntOffset(((text.x - 0.5f) * w).roundToInt(), ((text.y - 0.5f) * h).roundToInt()) }
            .graphicsLayer { if (now != null) move(text, now, h) }
            .then(if (selected) Modifier.border(2.dp, Color.White, RoundedCornerShape(8.dp)) else Modifier)
            .pointerInput(text.id) { detectTapGestures { if (!live) onSelect(text.id) } }
            .pointerInput(text.id, w, h) {
                detectDragGestures(
                    onDragStart = { if (!live) onSelect(text.id) },
                    onDragEnd = onMoveEnd,
                    onDragCancel = onMoveEnd,
                ) { change, by ->
                    change.consume()
                    onMove(text.id, by.x / w, by.y / h)
                }
            },
    )
}

/** Lays a clip out as the export does: turned, mirrored, zoomed and moved. */
@Composable
private fun BoxWithConstraintsScope.Placed(clip: ClipItem, backdrop: Backdrop, content: @Composable (Modifier) -> Unit) {
    val scaleX = maxWidth.value / max(1, clip.turnedWidth)
    val scaleY = maxHeight.value / max(1, clip.turnedHeight)
    val scale = clip.zoom * if (backdrop == Backdrop.CROP) max(scaleX, scaleY) else min(scaleX, scaleY)
    val spareX = max(0f, clip.turnedWidth * scale - maxWidth.value) / 2f
    val spareY = max(0f, clip.turnedHeight * scale - maxHeight.value) / 2f
    content(
        Modifier
            .requiredSize((clip.video.width * scale).dp, (clip.video.height * scale).dp)
            .graphicsLayer {
                translationX = (clip.panX * spareX).dp.toPx()
                translationY = (clip.panY * spareY).dp.toPx()
                rotationZ = clip.quarterTurns * 90f
                this.scaleX = if (clip.mirrored) -1f else 1f
            },
    )
}

/** A handful of pixels stretched over the picture looks like the export's strong blur. */
@Composable
private fun SoftBackdrop(clip: ClipItem, stills: Stills, colors: ColorFilter?) {
    val picture = stills.tiny(clip) ?: return
    Image(
        bitmap = picture,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        filterQuality = FilterQuality.High,
        colorFilter = colors,
        modifier = Modifier.fillMaxSize().graphicsLayer {
            rotationZ = clip.quarterTurns * 90f
            scaleX = if (clip.mirrored) -1f else 1f
        },
    )
}

/** What the clip that is going away still covers, [turn] of the way through. */
private fun Modifier.leaving(kind: Transition, turn: Float): Modifier = when (kind) {
    Transition.DISSOLVE -> graphicsLayer { alpha = 1f - turn }
    Transition.BLACK, Transition.WHITE -> graphicsLayer { alpha = if (turn < 0.5f) 1f else 0f }
    Transition.SLIDE -> graphicsLayer { translationX = -size.width * turn }
    Transition.WIPE -> drawWithContent {
        clipRect(right = size.width * (1f - turn)) { this@drawWithContent.drawContent() }
    }
    Transition.CIRCLE -> drawWithContent {
        val radius = hypot(size.width, size.height) / 2f * turn
        val hole = Path().apply { addOval(Rect(Offset(size.width / 2, size.height / 2), radius)) }
        clipPath(hole, ClipOp.Difference) { this@drawWithContent.drawContent() }
    }
    Transition.NONE -> this
}

/** Mirrors the text motions in ProjectArgs. */
private fun androidx.compose.ui.graphics.GraphicsLayerScope.move(text: TextItem, now: Long, h: Int) {
    if (text.motion == TextMotion.NONE) return
    val span = min(ProjectArgs.MOTION_MS, (text.endMs - text.startMs) / 3).coerceAtLeast(1L).toFloat()
    val arrive = ((now - text.startMs) / span).coerceIn(0f, 1f)
    alpha = min(arrive, ((text.endMs - now) / span).coerceIn(0f, 1f))
    if (text.motion == TextMotion.RISE) translationY = h * ProjectArgs.RISE_SHARE * (1f - arrive)
    if (text.motion == TextMotion.POP) {
        scaleX = 0.6f + 0.4f * arrive
        scaleY = scaleX
    }
}

/** Single frames the preview needs besides the running video. */
private class Stills(private val reader: MediaReader) {
    private val pictures = mutableStateMapOf<String, ImageBitmap>()

    private fun lastKey(c: ClipItem) = "last|${c.video.uri}|${c.trim.endMs}"
    private fun tinyKey(c: ClipItem) = "tiny|${c.video.uri}|${c.trim.startMs / 1000}"

    fun last(clip: ClipItem) = pictures[lastKey(clip)]
    fun tiny(clip: ClipItem) = pictures[tinyKey(clip)]

    suspend fun load(project: EditProject) {
        val leaving = project.clips.filterIndexed { i, _ -> project.transitionMs(i + 1) > 0 }
        val blurred = if (project.backdrop == Backdrop.BLUR) project.clips else emptyList()
        val keep = (leaving.map(::lastKey) + blurred.map(::tinyKey)).toSet()
        pictures.keys.filter { it !in keep }.forEach { pictures.remove(it) }
        for (c in leaving) if (last(c) == null) {
            reader.still(c.video.uri, max(0L, c.trim.endMs - 60), 720, exact = true)
                ?.let { pictures[lastKey(c)] = it.asImageBitmap() }
        }
        for (c in blurred) if (tiny(c) == null) {
            reader.still(c.video.uri, c.trim.startMs, 16, exact = false)
                ?.let { pictures[tinyKey(c)] = it.asImageBitmap() }
        }
    }
}

/** The same falloff as FFmpeg's vignette filter. */
private fun Modifier.vignette(strength: Float): Modifier = drawBehind {
    val stops = Array(13) { i ->
        val r = i / 12f
        r to Color.Black.copy(alpha = 1f - cos(strength * ProjectArgs.VIGNETTE_ANGLE * r).pow(4))
    }
    drawRect(Brush.radialGradient(*stops, center = center, radius = hypot(size.width, size.height) / 2f))
}

/** A video on top of the clips, with a player of its own that follows the playhead. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun LayerView(
    layer: LayerItem,
    state: StudioState,
    w: Int,
    h: Int,
    onSelect: (String) -> Unit,
    onMove: (String, Float, Float) -> Unit,
    onMoveEnd: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val selected = layer.id == state.selectedId
    val live by rememberUpdatedState(selected)
    val player = remember(layer.video.uri, layer.trim) {
        ExoPlayer.Builder(context).build().apply {
            setSeekParameters(SeekParameters.EXACT)
            setMediaItem(
                MediaItem.Builder().setUri(layer.video.uri).setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(layer.trim.startMs)
                        .setEndPositionMs(layer.trim.endMs)
                        .build(),
                ).build(),
            )
            prepare()
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    val at = state.playheadMs - layer.startMs
    val sync = remember(player) { SoundSync() }
    LaunchedEffect(player, state.playing, at) {
        if (state.playing && at >= 0) {
            player.follow(sync, at)
            player.play()
        } else {
            player.pause()
            player.seekTo(at.coerceAtLeast(0L))
        }
    }
    LaunchedEffect(player, layer.volume, state.recording) {
        player.volume = if (state.recording) 0f else layer.volume.coerceIn(0f, 1f)
    }
    val width = layer.size * w
    AndroidView(
        factory = { ctx -> TextureView(ctx) },
        update = { player.setVideoTextureView(it) },
        modifier = Modifier
            .offset { IntOffset(((layer.x - 0.5f) * w).roundToInt(), ((layer.y - 0.5f) * h).roundToInt()) }
            .requiredSize(with(density) { width.toDp() }, with(density) { (width / layer.ratio).toDp() })
            .graphicsLayer { alpha = if (at >= 0) 1f else 0f }
            .then(if (selected) Modifier.border(2.dp, Color.White) else Modifier)
            .pointerInput(layer.id) { detectTapGestures { if (!live) onSelect(layer.id) } }
            .pointerInput(layer.id, w, h) {
                detectDragGestures(
                    onDragStart = { if (!live) onSelect(layer.id) },
                    onDragEnd = onMoveEnd,
                    onDragCancel = onMoveEnd,
                ) { change, by ->
                    change.consume()
                    onMove(layer.id, by.x / w, by.y / h)
                }
            },
    )
}

/** Stays with the picture; while the player is still loading, there is nothing to correct. */
private fun ExoPlayer.follow(sync: SoundSync, want: Long, loopMs: Long = 0L) {
    // Moved back after it had already finished.
    if (playbackState == Player.STATE_ENDED && want < currentPosition - SoundSync.JUMP_MS) return seekTo(want)
    if (playbackState != Player.STATE_READY) return
    when (val step = sync.step(currentPosition, want, SystemClock.elapsedRealtime(), loopMs)) {
        is SoundSync.Step.Seek -> seekTo(step.ms)
        is SoundSync.Step.Speed -> if (playbackParameters.speed != step.value) setPlaybackSpeed(step.value)
    }
}

private fun fadeAmount(p: EditProject, ms: Long): Float {
    val fade = ProjectArgs.FADE_MS.toFloat()
    val opening = if (p.fadeIn) 1f - ms / fade else 0f
    val closing = if (p.fadeOut) 1f - (p.durationMs - ms) / fade else 0f
    return max(opening, closing).coerceIn(0f, 1f)
}

/** Player volume stops at 1, so a boosted clip only gets louder in the export. */
private fun ExoPlayer.applyClip(clip: ClipItem?, muted: Boolean) {
    if (clip == null) return
    if (playbackParameters.speed != clip.speed) playbackParameters = PlaybackParameters(clip.speed)
    volume = if (muted) 0f else clip.volume.coerceIn(0f, 1f)
}

private fun ColorAdjust.paint(): Paint? =
    values()?.let { Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix(it)) } }

private fun ColorAdjust.values(): FloatArray? {
    if (isNeutral) return null
    val m = matrix()
    val o = m[9] * 255f
    return floatArrayOf(
            m[0], m[1], m[2], 0f, o,
            m[3], m[4], m[5], 0f, o,
            m[6], m[7], m[8], 0f, o,
            0f, 0f, 0f, 1f, 0f,
    )
}

/** One small audio player per extra sound, kept in step with the picture. */
private class SoundPlayers(private val context: android.content.Context) {

    private class Entry(val player: ExoPlayer, val source: Any) {
        val sync = SoundSync()
        /** Where the waiting player was last put. */
        var parkedAt = -1L
    }

    private val entries = mutableMapOf<String, Entry>()

    fun sync(project: EditProject, now: Long, playing: Boolean = true) {
        val gone = entries.keys - project.sounds.map { it.id }.toSet()
        gone.forEach { entries.remove(it)?.player?.release() }

        project.sounds.forEach { sound ->
            val length = sound.lengthMs(project.durationMs)
            val at = now - sound.startMs
            if (at !in -READY_MS until length || sound.volume <= 0f) {
                entries[sound.id]?.player?.pause()
                return@forEach
            }
            val entry = entryFor(sound)
            val player = entry.player
            val cycle = if (sound.loop) sound.trim.durationMs.coerceAtLeast(1L) else 0L
            val from = at.coerceAtLeast(0L)
            val want = if (cycle > 0L) from % cycle else from
            if (at < 0 || !playing) {
                // Waits at its first moment with the sound already loaded.
                player.pause()
                if (entry.parkedAt != want) {
                    entry.parkedAt = want
                    player.setPlaybackSpeed(1f)
                    player.seekTo(want)
                }
                return@forEach
            }
            entry.parkedAt = -1L
            player.follow(entry.sync, want, cycle)
            player.play()
            player.volume = (sound.volume * sound.fadeAt(at, length)).coerceIn(0f, 1f)
        }
    }

    private fun entryFor(sound: SoundItem): Entry {
        val source = Triple(sound.uri, sound.trim, sound.loop)
        entries[sound.id]?.let { if (it.source == source) return it else it.player.release() }
        val player = ExoPlayer.Builder(context).build().apply {
            // The sound may come from a video; its picture is not needed.
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_VIDEO, true).build()
            setMediaItem(
                MediaItem.Builder().setUri(sound.uri).setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(sound.trim.startMs)
                        .setEndPositionMs(sound.trim.endMs)
                        .build(),
                ).build(),
            )
            repeatMode = if (sound.loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            prepare()
        }
        return Entry(player, source).also { entries[sound.id] = it }
    }

    fun pause() = entries.values.forEach { it.player.pause() }

    fun release() {
        entries.values.forEach { it.player.release() }
        entries.clear()
    }

    private fun SoundItem.fadeAt(at: Long, length: Long): Float {
        val fade = minOf(ProjectArgs.SOUND_FADE_MS, length / 2).coerceAtLeast(1L).toFloat()
        val opening = if (fadeIn) at / fade else 1f
        val closing = if (fadeOut) (length - at) / fade else 1f
        return min(opening, closing).coerceIn(0f, 1f)
    }
}
