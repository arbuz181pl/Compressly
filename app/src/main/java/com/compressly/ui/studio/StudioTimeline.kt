package com.compressly.ui.studio

import androidx.compose.ui.platform.LocalContext
import com.compressly.core.Feel
import com.compressly.ui.components.popIn
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.AutoAwesome
import android.net.Uri
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Title
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.compressly.core.Format
import com.compressly.data.ThumbnailStrip
import com.compressly.domain.ClipItem
import com.compressly.ui.components.VideoFrame
import com.compressly.ui.theme.Brand
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val CLIP_HEIGHT = 58.dp
private val LANE_HEIGHT = 34.dp
private val HANDLE = 22.dp

/** Compose cannot lay out anything much wider than this, so long projects zoom out. */
private const val MAX_WIDTH_PX = 200_000f

interface TimelineActions {
    fun scrub(ms: Long)
    fun pause()
    fun select(id: String?)
    fun trimClip(id: String, fromStart: Boolean, byMs: Long)
    fun moveSound(id: String, byMs: Long)
    fun trimSound(id: String, fromStart: Boolean, byMs: Long)
    fun moveLayer(id: String, byMs: Long)
    fun trimLayer(id: String, fromStart: Boolean, byMs: Long)
    fun moveText(id: String, byMs: Long)
    fun trimText(id: String, fromStart: Boolean, byMs: Long)
    fun settle()
}

/** The strip slides under a playhead that stays in the middle of the screen. */
@Composable
fun StudioTimeline(
    /** Without the playhead, so that playing only slides the strip and draws nothing anew. */
    state: StudioState,
    playheadMs: () -> Long,
    thumbnails: ThumbnailStrip,
    /** Width of one second, before the limit for very long projects. */
    secondWidth: Dp,
    actions: TimelineActions,
    modifier: Modifier = Modifier,
) {
    val project = state.project
    val total = project.durationMs.coerceAtLeast(1L)
    val density = LocalDensity.current
    val pxPerMs = with(density) { minOf(secondWidth.toPx(), MAX_WIDTH_PX / (total / 1000f)) } / 1000f
    fun width(ms: Long): Dp = with(density) { (ms * pxPerMs).toDp() }

    val scroll = rememberScrollState()
    val dragged by scroll.interactionSource.collectIsDraggedAsState()
    val livePlaying by rememberUpdatedState(state.playing)
    val liveScale by rememberUpdatedState(pxPerMs)
    val live by rememberUpdatedState(actions)

    LaunchedEffect(dragged) { if (dragged && livePlaying) live.pause() }

    val context = LocalContext.current
    val liveProject by rememberUpdatedState(project)

    // Finger moves the strip: the playhead follows.
    LaunchedEffect(scroll) {
        var before = -1
        snapshotFlow { scroll.value }.collect { x ->
            if (!livePlaying && scroll.isScrollInProgress) {
                val ms = (x / liveScale).roundToLong()
                live.scrub(ms)
                // A tick each time a cut passes under the playhead.
                val here = liveProject.indexAt(ms)
                if (before >= 0 && here != before) Feel.NOTCH.play(context)
                before = here
            }
        }
    }
    // Everything else moves the playhead: the strip follows.
    val livePlayhead by rememberUpdatedState(playheadMs)
    LaunchedEffect(pxPerMs, total) {
        snapshotFlow { livePlayhead() }.collect { ms ->
            val x = (ms * pxPerMs).roundToInt()
            if ((livePlaying || !scroll.isScrollInProgress) && abs(scroll.value - x) > 1) {
                // A finger on the strip interrupts this move; the next ones must still come through.
                try {
                    scroll.scrollTo(x)
                } catch (_: CancellationException) {
                    currentCoroutineContext().ensureActive()
                }
            }
        }
    }

    BoxWithConstraints(modifier.background(Brand.Cream)) {
        val half = maxWidth / 2
        Row(Modifier.fillMaxSize().horizontalScroll(scroll)) {
            Column(
                Modifier
                    .padding(horizontal = half)
                    .width(width(total))
                    .fillMaxHeight()
                    .pointerInput(Unit) { detectTapGestures { live.select(null) } },
            ) {
                Ruler(total, pxPerMs, scroll, with(density) { half.toPx() })
                Box(Modifier.fillMaxWidth().height(CLIP_HEIGHT)) {
                    project.clips.forEachIndexed { index, clip ->
                        key(clip.id) {
                            ClipBlock(
                                clip = clip,
                                x = width(project.startOf(index)),
                                w = width(clip.durationMs),
                                selected = clip.id == state.selectedId,
                                scroll = scroll,
                                half = half,
                                thumbnails = thumbnails,
                                onSelect = { live.select(clip.id) },
                                onTrim = { start, px -> live.trimClip(clip.id, start, (px / liveScale).roundToLong()) },
                                onSettle = { live.settle() },
                            )
                        }
                    }
                    project.clips.indices.filter { project.transitionMs(it) > 0 }.forEach { index ->
                        Icon(
                            Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = Brand.Ink,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .offset(x = width(project.startOf(index)) - 12.dp)
                                .size(24.dp)
                                .background(Brand.Yellow, RoundedCornerShape(50))
                                .padding(5.dp),
                        )
                    }
                }
                Column(Modifier.fillMaxWidth().padding(top = 6.dp).verticalScroll(rememberScrollState())) {
                    Lanes(project.layers, { it.startMs }, { it.endMs(total) }) { layer ->
                        key(layer.id) {
                            Bar(
                                x = width(layer.startMs),
                                w = width(layer.endMs(total) - layer.startMs),
                                label = layer.video.shortName,
                                icon = Icons.Filled.PictureInPicture,
                                color = Brand.Yellow,
                                selected = layer.id == state.selectedId,
                                onSelect = { live.select(layer.id) },
                                onMove = { live.moveLayer(layer.id, (it / liveScale).roundToLong()) },
                                onTrim = { start, px -> live.trimLayer(layer.id, start, (px / liveScale).roundToLong()) },
                                onSettle = { live.settle() },
                            )
                        }
                    }
                    Lanes(project.texts, { it.startMs }, { it.endMs }) { text ->
                        key(text.id) {
                            Bar(
                                x = width(text.startMs),
                                w = width(text.endMs - text.startMs),
                                label = text.text,
                                icon = Icons.Filled.Title,
                                color = Brand.Sky,
                                selected = text.id == state.selectedId,
                                onSelect = { live.select(text.id) },
                                onMove = { live.moveText(text.id, (it / liveScale).roundToLong()) },
                                onTrim = { start, px -> live.trimText(text.id, start, (px / liveScale).roundToLong()) },
                                onSettle = { live.settle() },
                            )
                        }
                    }
                    Lanes(project.sounds, { it.startMs }, { it.endMs(total) }) { sound ->
                        key(sound.id) {
                            Bar(
                                x = width(sound.startMs),
                                w = width(sound.lengthMs(total)),
                                label = sound.name,
                                icon = Icons.Filled.MusicNote,
                                color = Brand.Coral,
                                selected = sound.id == state.selectedId,
                                onSelect = { live.select(sound.id) },
                                onMove = { live.moveSound(sound.id, (it / liveScale).roundToLong()) },
                                onTrim = { start, px -> live.trimSound(sound.id, start, (px / liveScale).roundToLong()) },
                                onSettle = { live.settle() },
                            )
                        }
                    }
                }
            }
        }
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .width(3.dp)
                .fillMaxHeight()
                .background(Brand.Ink, RoundedCornerShape(2.dp)),
        )
    }
}

/** Stacks items that overlap in time onto separate rows. */
@Composable
private fun <T> Lanes(items: List<T>, start: (T) -> Long, end: (T) -> Long, block: @Composable (T) -> Unit) {
    val rows = mutableListOf<MutableList<T>>()
    items.sortedBy(start).forEach { item ->
        val free = rows.firstOrNull { end(it.last()) <= start(item) }
        if (free != null) free += item else rows += mutableListOf(item)
    }
    rows.forEach { row ->
        Box(Modifier.fillMaxWidth().height(LANE_HEIGHT + 4.dp)) { row.forEach { block(it) } }
    }
}

@Composable
private fun Ruler(total: Long, pxPerMs: Float, scroll: ScrollState, halfPx: Float) {
    val density = LocalDensity.current
    val gapPx = with(density) { 64.dp.toPx() }
    val step = longArrayOf(500, 1000, 2000, 5000, 10_000, 30_000, 60_000, 300_000, 600_000)
        .firstOrNull { it * pxPerMs >= gapPx } ?: 1_800_000L
    Box(Modifier.fillMaxWidth().height(22.dp)) {
        // Only the labels on screen; an hour of video would otherwise mean thousands.
        val shown by remember(pxPerMs, step, total, halfPx) {
            derivedStateOf {
                val from = ((scroll.value - halfPx) / pxPerMs / step).toLong().coerceAtLeast(0L)
                from..((scroll.value + halfPx) / pxPerMs / step).toLong().coerceAtMost(total / step)
            }
        }
        for (i in shown) {
            val ms = i * step
            Text(
                if (step < 1000) Format.preciseDuration(ms) else Format.duration(ms),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                softWrap = false,
                modifier = Modifier.offset(x = with(density) { (ms * pxPerMs).toDp() }).padding(top = 3.dp),
            )
        }
    }
}

@Composable
private fun ClipBlock(
    clip: ClipItem,
    x: Dp,
    w: Dp,
    selected: Boolean,
    scroll: ScrollState,
    half: Dp,
    thumbnails: ThumbnailStrip,
    onSelect: () -> Unit,
    onTrim: (Boolean, Float) -> Unit,
    onSettle: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val density = LocalDensity.current
    Box(Modifier.offset(x = x).width(w).fillMaxHeight().popIn()) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 1.dp)
                .clip(shape)
                .background(Brand.Lilac)
                .clickable(onClick = onSelect)
                .semantics { contentDescription = clip.video.shortName },
        ) {
            val cell = 58.dp
            val count = max(1, ceil(w / cell).toInt())
            val shown by remember(x, half, count, density) {
                derivedStateOf {
                    val seen = with(density) { (scroll.value.toDp() - half - x) / cell }
                    val span = half * 2 / cell
                    (seen.toInt() - 1).coerceIn(0, count - 1)..((seen + span).toInt() + 1).coerceIn(0, count - 1)
                }
            }
            for (i in shown) {
                key(i) {
                    val at = clip.trim.startMs + clip.trim.durationMs * i / count
                    Thumb(clip.video.uri, at, thumbnails, Modifier.offset(x = cell * i).width(cell).fillMaxHeight())
                }
            }
            // Very short clips have no room for the label.
            if (clip.speed != 1f && w > 56.dp) {
                Text(
                    "${Format.times(clip.speed)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Brand.Ink,
                    modifier = Modifier
                        .padding(5.dp)
                        .background(Brand.Yellow, RoundedCornerShape(50))
                        .padding(horizontal = 7.dp),
                )
            }
        }
        if (selected) Handles(shape, onTrim, onSettle)
    }
}

/** Rounded to a second so that dragging a handle does not decode a new frame per pixel. */
@Composable
private fun Thumb(uri: Uri, ms: Long, strip: ThumbnailStrip, modifier: Modifier) =
    VideoFrame(uri, ms / 1000 * 1000, strip, modifier, targetWidthDp = 80, targetHeightDp = 60)

@Composable
private fun Bar(
    x: Dp,
    w: Dp,
    label: String,
    icon: ImageVector,
    color: Color,
    selected: Boolean,
    onSelect: () -> Unit,
    onMove: (Float) -> Unit,
    onTrim: (Boolean, Float) -> Unit,
    onSettle: () -> Unit,
) {
    val shape = RoundedCornerShape(11.dp)
    val move by rememberUpdatedState(onMove)
    val settle by rememberUpdatedState(onSettle)
    val context = LocalContext.current
    Box(Modifier.offset(x = x).width(w).height(LANE_HEIGHT).popIn()) {
        Row(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 1.dp)
                .clip(shape)
                .background(color)
                .clickable(onClick = onSelect)
                .then(
                    // Until it is selected, a swipe over it should still scroll the strip.
                    if (selected) Modifier.pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { Feel.LIFT.play(context) },
                            onDragEnd = { settle(); Feel.DROP.play(context) },
                            onDragCancel = { settle() },
                        ) { change, by -> change.consume(); move(by) }
                    } else Modifier,
                )
                .padding(horizontal = if (selected) HANDLE else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = Brand.Ink, modifier = Modifier.width(16.dp))
            Text(
                label.replace('\n', ' '),
                style = MaterialTheme.typography.labelMedium,
                color = Brand.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 5.dp),
            )
        }
        if (selected) Handles(shape, onTrim, onSettle)
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.Handles(
    shape: RoundedCornerShape,
    onTrim: (Boolean, Float) -> Unit,
    onSettle: () -> Unit,
) {
    Box(Modifier.fillMaxSize().border(3.dp, Brand.Ink, shape))
    Grip(Modifier.align(Alignment.CenterStart), { onTrim(true, it) }, onSettle)
    Grip(Modifier.align(Alignment.CenterEnd), { onTrim(false, it) }, onSettle)
}

@Composable
private fun Grip(modifier: Modifier, onDrag: (Float) -> Unit, onSettle: () -> Unit) {
    val drag by rememberUpdatedState(onDrag)
    val settle by rememberUpdatedState(onSettle)
    val context = LocalContext.current
    Box(
        modifier
            .width(HANDLE)
            .fillMaxHeight()
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { Feel.LIFT.play(context) },
                    onDragEnd = { settle(); Feel.DROP.play(context) },
                    onDragCancel = { settle() },
                ) { change, by -> change.consume(); drag(by) }
            }
            .background(Brand.Ink, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.width(3.dp).heightIn(max = 18.dp).fillMaxHeight(0.5f).background(Brand.Cream, RoundedCornerShape(2.dp)))
    }
}
