package com.compressly.ui.studio

import com.compressly.ui.components.tell
import com.compressly.ui.components.NewsHost
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import com.compressly.domain.SpeedCurve
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.AcUnit
import com.compressly.ui.components.squish
import androidx.compose.ui.draw.clip
import androidx.compose.material3.ripple
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.AnimatedContent
import com.compressly.domain.Transition
import com.compressly.domain.TextMotion
import com.compressly.domain.Backdrop
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.AutoAwesome
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Gradient
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Title
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.compressly.R
import com.compressly.core.Format
import com.compressly.data.ThumbnailStrip
import com.compressly.domain.CanvasShape
import com.compressly.domain.ColorAdjust
import com.compressly.domain.Look
import com.compressly.ui.theme.AppShapes
import com.compressly.ui.theme.Brand

private enum class Panel { SOUND_FROM, SHAPE, LOOK, FADES, SPEED, VOLUME, TRANSITION, FRAMING, SOUND_FADES, TEXT_STYLE, STICKERS, LAYER_SIZE, HELP }

/** One line under a panel title, where the title alone does not say enough. */
@StringRes
private fun Panel.note(): Int? = when (this) {
    Panel.SPEED -> R.string.speed_note
    Panel.TRANSITION -> R.string.about_transition
    Panel.SHAPE -> R.string.shape_note
    Panel.FRAMING -> R.string.about_framing
    Panel.FADES -> R.string.fades_note
    Panel.SOUND_FADES -> R.string.about_sound_fades
    Panel.STICKERS -> R.string.stickers_note
    Panel.LAYER_SIZE -> R.string.layer_note
    else -> null
}

private val ClipHelp = listOf(
    R.string.split to R.string.about_split, R.string.transition to R.string.about_transition,
    R.string.framing to R.string.about_framing, R.string.reverse to R.string.about_reverse,
    R.string.detach_sound to R.string.about_detach, R.string.save_frame to R.string.about_frame,
)
private val SoundHelp = listOf(
    R.string.fades to R.string.about_sound_fades, R.string.loop to R.string.about_loop,
    R.string.split to R.string.about_split,
)
private val ProjectHelp = listOf(
    R.string.overlay to R.string.about_overlay, R.string.split to R.string.about_split,
    R.string.freeze to R.string.about_freeze, R.string.shape to R.string.shape_note,
    R.string.look to R.string.about_look, R.string.fades to R.string.fades_note,
    R.string.save_frame to R.string.about_frame,
)

private val TextColors = listOf(
    0xFFFFFDF6.toInt(), 0xFF2A1640.toInt(), 0xFFFFD02E.toInt(),
    0xFFFF6B57.toInt(), 0xFF8ED8FF.toInt(), 0xFF7BE0A3.toInt(), 0xFFFFB9DC.toInt(),
)

private val Stickers = listOf(
    "\uD83D\uDE02", "\uD83D\uDE0D", "\uD83D\uDE0E", "\uD83E\uDD2F", "\uD83D\uDE31", "\uD83D\uDD25", "\u2764\uFE0F", "\uD83D\uDC4D",
    "\uD83D\uDC4F", "\uD83C\uDF89", "\u2B50", "\u26A1", "\uD83D\uDCAF", "\uD83D\uDC80", "\uD83D\uDC40", "\uD83D\uDE80",
    "\uD83C\uDFC6", "\uD83D\uDC51", "\u27A1\uFE0F", "\u2B07\uFE0F",
)

@Composable
fun StudioScreen(
    vm: StudioViewModel,
    state: StudioState,
    thumbnails: ThumbnailStrip,
    onClose: () -> Unit,
    onExported: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val project = state.project
    if (project.clips.isEmpty()) return

    var panel by remember { mutableStateOf<Panel?>(null) }
    var typing by rememberSaveable { mutableStateOf<String?>(null) }
    var exporting by rememberSaveable { mutableStateOf(false) }
    var zoom by rememberSaveable { mutableFloatStateOf(56f) }
    val wide by animateFloatAsState(zoom, spring(0.85f, 380f), label = "zoom")
    val snackbar = remember { SnackbarHostState() }

    // A panel belongs to what was selected when it was opened.
    LaunchedEffect(state.selectedId) { panel = null }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.tell(resources.getString(it), good = it == R.string.frame_saved)
            vm.messageShown()
        }
    }

    val pickClips = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) {
        vm.addClips(it)
    }
    val pickAudio = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        vm.addSound(uri)
        panel = null
    }
    val pickVideoSound = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        vm.addSound(uri)
        panel = null
    }
    val askMicrophone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) vm.startVoice() else vm.voiceRefused()
        panel = null
    }
    val pickLayer = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        vm.addLayer(uri)
    }
    val anyMedia = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
    val onlyVideos = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)

    val actions = remember(vm) {
        object : TimelineActions {
            override fun scrub(ms: Long) = vm.seek(ms)
            override fun pause() = vm.setPlaying(false)
            override fun select(id: String?) = vm.select(id)
            override fun trimClip(id: String, fromStart: Boolean, byMs: Long) = vm.trimClip(id, fromStart, byMs)
            override fun moveSound(id: String, byMs: Long) = vm.moveSound(id, byMs)
            override fun trimSound(id: String, fromStart: Boolean, byMs: Long) = vm.trimSound(id, fromStart, byMs)
            override fun moveLayer(id: String, byMs: Long) = vm.moveLayer(id, byMs)
            override fun trimLayer(id: String, fromStart: Boolean, byMs: Long) = vm.trimLayer(id, fromStart, byMs)
            override fun moveText(id: String, byMs: Long) = vm.moveText(id, byMs)
            override fun trimText(id: String, fromStart: Boolean, byMs: Long) = vm.trimText(id, fromStart, byMs)
            override fun settle() = vm.settle()
        }
    }

    // The playhead moves thirty times a second, and most of the screen has no use for it.
    val live by rememberUpdatedState(state)
    val still = remember(state.copy(playheadMs = 0L)) { state }

    BackHandler {
        when {
            panel != null -> panel = null
            state.selectedId != null -> vm.select(state.selectedId)
            else -> onClose()
        }
    }

    Column(Modifier.fillMaxSize().background(Brand.Yellow).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { vm.setPlaying(false); onClose() }) {
                Icon(Icons.Filled.Close, stringResource(R.string.close))
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = vm::undo, enabled = state.canUndo) {
                Icon(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.undo))
            }
            IconButton(onClick = vm::redo, enabled = state.canRedo) {
                Icon(Icons.AutoMirrored.Filled.Redo, stringResource(R.string.redo))
            }
            Button(
                onClick = { vm.setPlaying(false); exporting = true },
                shape = AppShapes.pill,
                modifier = Modifier.padding(start = 6.dp, end = 6.dp),
            ) { Text(stringResource(R.string.export)) }
        }

        Box(Modifier.weight(1f).fillMaxWidth().background(Brand.Sky).padding(12.dp), Alignment.Center) {
            StudioPreview(
                state = state,
                onPosition = vm::seek,
                onPlaying = vm::setPlaying,
                onSelect = { if (it != state.selectedId) vm.select(it) },
                onMoveText = { id, dx, dy ->
                    vm.changeText(id, "place") {
                        it.copy(x = (it.x + dx).coerceIn(0f, 1f), y = (it.y + dy).coerceIn(0f, 1f))
                    }
                },
                onMoveLayer = { id, dx, dy ->
                    vm.changeLayer(id, "place") {
                        it.copy(x = (it.x + dx).coerceIn(0f, 1f), y = (it.y + dy).coerceIn(0f, 1f))
                    }
                },
                onMoveEnd = vm::settle,
                onFrameClip = vm::frameClip,
                onFailure = { vm.previewFailed() },
                modifier = Modifier.fillMaxSize(),
            )
            if (state.loading) CircularProgressIndicator()
            NewsHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }

        Row(
            Modifier.fillMaxWidth().background(Brand.Coral).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.recording) Icon(Icons.Filled.Mic, stringResource(R.string.voice), Modifier.padding(start = 8.dp))
            Text(
                "${Format.preciseDuration(state.playheadMs)} / ${Format.duration(project.durationMs)}",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
            )
            IconButton(onClick = { vm.setPlaying(!state.playing) }) {
                AnimatedContent(
                    targetState = if (state.recording) Icons.Filled.Stop else if (state.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    transitionSpec = {
                        (scaleIn(spring(0.5f, 700f), 0.4f) + fadeIn(tween(100)))
                            .togetherWith(scaleOut(tween(90), 0.4f) + fadeOut(tween(90)))
                    },
                    label = "play",
                ) { icon ->
                    Icon(
                        icon,
                        stringResource(if (icon == Icons.Filled.PlayArrow) R.string.play else R.string.pause),
                        Modifier.size(32.dp),
                    )
                }
            }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                IconButton(onClick = { zoom = (zoom / 1.6f).coerceAtLeast(6f) }) {
                    Icon(Icons.Filled.ZoomOut, stringResource(R.string.zoom_out))
                }
                IconButton(onClick = { zoom = (zoom * 1.6f).coerceAtMost(260f) }) {
                    Icon(Icons.Filled.ZoomIn, stringResource(R.string.zoom_in))
                }
            }
        }

        StudioTimeline(
            state = still,
            playheadMs = { live.playheadMs },
            thumbnails = thumbnails,
            secondWidth = wide.dp,
            actions = actions,
            modifier = Modifier.fillMaxWidth().height(172.dp),
        )

        Column(Modifier.fillMaxWidth().background(Brand.Lilac).navigationBarsPadding()) {
            AnimatedContent(
                targetState = panel,
                transitionSpec = {
                    (fadeIn(tween(180)) + slideInVertically(spring(0.8f, 500f)) { it / 3 })
                        .togetherWith(fadeOut(tween(110)))
                        .using(SizeTransform(clip = false) { _, _ -> spring(0.85f, 600f) })
                },
                label = "panel",
            ) { open ->
                if (open == null) Spacer(Modifier.fillMaxWidth())
                else ToolPanel(
                    panel = open,
                    state = still,
                    vm = vm,
                    onClose = { panel = null },
                    onAudioFile = { pickAudio.launch(arrayOf("audio/*")) },
                    onVideoSound = { pickVideoSound.launch(onlyVideos) },
                    onVoice = { askMicrophone.launch(android.Manifest.permission.RECORD_AUDIO) },
                )
            }
            val group = when {
                state.clip != null -> 1
                state.sound != null -> 2
                state.text != null -> 3
                state.layer != null -> 4
                else -> 0
            }
            AnimatedContent(
                targetState = group,
                transitionSpec = {
                    (fadeIn(tween(200)) + slideInVertically(spring(0.7f, 500f)) { it / 2 })
                        .togetherWith(fadeOut(tween(90)))
                },
                label = "tools",
            ) { shown -> Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                fun toggle(p: Panel) { panel = if (panel == p) null else p }
                when {
                    shown == 1 -> {
                        val clip = state.clip ?: return@Row
                        Tool(Icons.Filled.ContentCut, R.string.split, onClick = vm::split)
                        Tool(Icons.Filled.Speed, R.string.speed, panel == Panel.SPEED) { toggle(Panel.SPEED) }
                        Tool(Icons.AutoMirrored.Filled.VolumeUp, R.string.volume, panel == Panel.VOLUME) { toggle(Panel.VOLUME) }
                        Tool(Icons.Filled.Delete, R.string.delete, onClick = vm::delete)
                        if (project.clips.first().id != clip.id) {
                            Tool(Icons.Filled.AutoAwesome, R.string.transition, panel == Panel.TRANSITION) { toggle(Panel.TRANSITION) }
                        }
                        Tool(Icons.Filled.Crop, R.string.framing, panel == Panel.FRAMING) { toggle(Panel.FRAMING) }
                        Tool(Icons.Filled.FastRewind, R.string.reverse, onClick = vm::reverseClip)
                        Tool(Icons.AutoMirrored.Filled.RotateRight, R.string.rotate) {
                            vm.changeClip { it.copy(quarterTurns = (it.quarterTurns + 1) % 4) }
                        }
                        Tool(Icons.Filled.Flip, R.string.mirror, clip.mirrored) {
                            vm.changeClip { it.copy(mirrored = !it.mirrored) }
                        }
                        Tool(Icons.Filled.GraphicEq, R.string.detach_sound, onClick = vm::detachSound)
                        Tool(Icons.Filled.ContentCopy, R.string.duplicate, onClick = vm::duplicate)
                        if (project.clips.size > 1) {
                            Tool(Icons.Filled.KeyboardArrowLeft, R.string.move_earlier) { vm.moveClip(-1) }
                            Tool(Icons.Filled.KeyboardArrowRight, R.string.move_later) { vm.moveClip(1) }
                        }
                        Tool(Icons.Filled.PhotoCamera, R.string.save_frame, onClick = vm::saveFrame)
                        Tool(Icons.AutoMirrored.Filled.HelpOutline, R.string.help, panel == Panel.HELP) { toggle(Panel.HELP) }
                    }

                    shown == 2 -> {
                        val sound = state.sound ?: return@Row
                        Tool(Icons.AutoMirrored.Filled.VolumeUp, R.string.volume, panel == Panel.VOLUME) { toggle(Panel.VOLUME) }
                        Tool(Icons.Filled.Gradient, R.string.fades, panel == Panel.SOUND_FADES) { toggle(Panel.SOUND_FADES) }
                        Tool(Icons.Filled.Repeat, R.string.loop, sound.loop) { vm.changeSound { it.copy(loop = !it.loop) } }
                        Tool(Icons.AutoMirrored.Filled.HelpOutline, R.string.help, panel == Panel.HELP) { toggle(Panel.HELP) }
                        Tool(Icons.Filled.ContentCut, R.string.split, onClick = vm::split)
                        Tool(Icons.Filled.ContentCopy, R.string.duplicate, onClick = vm::duplicate)
                        Tool(Icons.Filled.Delete, R.string.delete, onClick = vm::delete)
                    }

                    shown == 3 -> {
                        val text = state.text ?: return@Row
                        Tool(Icons.Filled.Edit, R.string.edit_text) { typing = text.text }
                        Tool(Icons.Filled.Palette, R.string.style, panel == Panel.TEXT_STYLE) { toggle(Panel.TEXT_STYLE) }
                        Tool(Icons.Filled.ContentCopy, R.string.duplicate, onClick = vm::duplicate)
                        Tool(Icons.Filled.Delete, R.string.delete, onClick = vm::delete)
                    }

                    shown == 4 -> {
                        Tool(Icons.Filled.AspectRatio, R.string.size, panel == Panel.LAYER_SIZE) { toggle(Panel.LAYER_SIZE) }
                        if (state.layer?.video?.hasAudio == true) {
                            Tool(Icons.AutoMirrored.Filled.VolumeUp, R.string.volume, panel == Panel.VOLUME) { toggle(Panel.VOLUME) }
                        }
                        Tool(Icons.Filled.Delete, R.string.delete, onClick = vm::delete)
                    }

                    else -> {
                        Tool(Icons.Filled.Add, R.string.add_clip) { pickClips.launch(anyMedia) }
                        Tool(Icons.Filled.MusicNote, R.string.sound, panel == Panel.SOUND_FROM) { toggle(Panel.SOUND_FROM) }
                        Tool(Icons.Filled.Title, R.string.text) { typing = "" }
                        Tool(Icons.Filled.EmojiEmotions, R.string.stickers, panel == Panel.STICKERS) { toggle(Panel.STICKERS) }
                        Tool(Icons.Filled.PictureInPicture, R.string.overlay) { pickLayer.launch(anyMedia) }
                        Tool(Icons.Filled.ContentCut, R.string.split, onClick = vm::split)
                        Tool(Icons.Filled.AcUnit, R.string.freeze, onClick = vm::freeze)
                        Tool(Icons.Filled.AspectRatio, R.string.shape, panel == Panel.SHAPE) { toggle(Panel.SHAPE) }
                        Tool(Icons.Filled.Palette, R.string.look, panel == Panel.LOOK) { toggle(Panel.LOOK) }
                        Tool(Icons.Filled.Gradient, R.string.fades, panel == Panel.FADES) { toggle(Panel.FADES) }
                        Tool(Icons.Filled.PhotoCamera, R.string.save_frame, onClick = vm::saveFrame)
                        Tool(Icons.AutoMirrored.Filled.HelpOutline, R.string.help, panel == Panel.HELP) { toggle(Panel.HELP) }
                    }
                }
            } }
        }
    }

    typing?.let { current ->
        val target = state.text
        TextDialog(
            initial = current,
            onDismiss = { typing = null },
            onDone = { value ->
                if (target != null) vm.changeText(target.id) { it.copy(text = value) } else vm.addText(value)
                typing = null
            },
        )
    }

    if (exporting) {
        ExportSheet(
            state = state,
            vm = vm,
            onDismiss = { exporting = false },
            onExport = {
                vm.settle()
                if (vm.export()) {
                    exporting = false
                    onExported()
                }
            },
        )
    }
}

@Composable
private fun Tool(icon: ImageVector, @StringRes label: Int, active: Boolean = false, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val back by animateColorAsState(if (active) Brand.Yellow else Brand.Yellow.copy(alpha = 0f), label = "tool")
    Column(
        Modifier
            .squish(touch, 0.86f)
            .widthIn(min = 68.dp)
            .clip(AppShapes.medium)
            .background(back)
            .clickable(touch, ripple(), onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = Brand.Ink)
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

@Composable
private fun ToolPanel(
    panel: Panel,
    state: StudioState,
    vm: StudioViewModel,
    onClose: () -> Unit,
    onAudioFile: () -> Unit,
    onVideoSound: () -> Unit,
    onVoice: () -> Unit,
) {
    val project = state.project
    Surface(
        shape = AppShapes.cardLarge,
        color = Brand.Cream,
        modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 10.dp),
    ) {
        Column(
            Modifier.heightIn(max = 230.dp).padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(
                        when (panel) {
                            Panel.SOUND_FROM -> R.string.add_sound
                            Panel.SHAPE -> R.string.shape
                            Panel.LOOK -> R.string.look
                            Panel.FADES, Panel.SOUND_FADES -> R.string.fades
                            Panel.SPEED -> R.string.speed
                            Panel.VOLUME -> R.string.volume
                            Panel.TEXT_STYLE -> R.string.style
                            Panel.TRANSITION -> R.string.transition
                            Panel.FRAMING -> R.string.framing
                            Panel.STICKERS -> R.string.stickers
                            Panel.LAYER_SIZE -> R.string.size
                            Panel.HELP -> R.string.help
                        },
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, stringResource(R.string.close)) }
            }
            panel.note()?.let {
                Text(
                    stringResource(it),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(end = 10.dp, bottom = 6.dp),
                )
            }
            when (panel) {
                Panel.HELP -> Column(
                    Modifier.verticalScrollState().padding(end = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val rows = if (state.clip != null) ClipHelp else if (state.sound != null) SoundHelp else ProjectHelp
                    rows.forEach { (name, about) ->
                        Column {
                            Text(stringResource(name), style = MaterialTheme.typography.labelLarge)
                            Text(stringResource(about), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                Panel.SOUND_FROM -> {
                Choices {
                    Pill(stringResource(R.string.audio_file), icon = Icons.Filled.AudioFile, onClick = onAudioFile)
                    Pill(stringResource(R.string.from_video), icon = Icons.Filled.VideoFile, onClick = onVideoSound)
                    Pill(stringResource(R.string.record_voice), icon = Icons.Filled.Mic, onClick = onVoice)
                }
                if (project.sounds.any { !it.voice }) {
                    Choices {
                        Pill(stringResource(R.string.duck), project.duck) { vm.changeProject { it.copy(duck = !it.duck) } }
                    }
                    Text(stringResource(R.string.duck_note), style = MaterialTheme.typography.bodySmall)
                }
                }

                Panel.SHAPE -> {
                    Choices {
                        CanvasShape.entries.forEach { shape ->
                            Pill(shape.label.ifEmpty { stringResource(R.string.original) }, project.shape == shape) {
                                vm.changeProject { it.copy(shape = shape) }
                            }
                        }
                    }
                    Choices {
                        Backdrop.entries.forEach { backdrop ->
                            Pill(stringResource(backdrop.label()), project.backdrop == backdrop) {
                                vm.changeProject { it.copy(backdrop = backdrop) }
                            }
                        }
                    }
                }

                Panel.LOOK -> Column(Modifier.verticalScrollState()) {
                    Choices {
                        Look.entries.forEach { look ->
                            Pill(stringResource(look.label()), project.adjust == look.adjust) {
                                vm.changeProject { it.copy(adjust = look.adjust) }
                            }
                        }
                    }
                    val a = project.adjust
                    fun set(tag: String, change: (ColorAdjust) -> ColorAdjust) =
                        vm.changeProject(tag) { it.copy(adjust = change(it.adjust)) }
                    Knob(R.string.brightness, a.brightness, -1f..1f, vm::settle) { v -> set("b") { it.copy(brightness = v) } }
                    Knob(R.string.contrast, a.contrast, 0.5f..1.5f, vm::settle) { v -> set("c") { it.copy(contrast = v) } }
                    Knob(R.string.saturation, a.saturation, 0f..2f, vm::settle) { v -> set("s") { it.copy(saturation = v) } }
                    Knob(R.string.vignette, project.vignette, 0f..1f, vm::settle) { v ->
                        vm.changeProject("v") { it.copy(vignette = v) }
                    }
                    Knob(R.string.warmth, a.warmth, -1f..1f, vm::settle) { v -> set("w") { it.copy(warmth = v) } }
                }

                Panel.FADES -> Choices {
                    Pill(stringResource(R.string.fade_in), project.fadeIn) { vm.changeProject { it.copy(fadeIn = !it.fadeIn) } }
                    Pill(stringResource(R.string.fade_out), project.fadeOut) { vm.changeProject { it.copy(fadeOut = !it.fadeOut) } }
                }

                Panel.SOUND_FADES -> Choices {
                    val sound = state.sound ?: return@Choices
                    Pill(stringResource(R.string.fade_in), sound.fadeIn) { vm.changeSound { it.copy(fadeIn = !it.fadeIn) } }
                    Pill(stringResource(R.string.fade_out), sound.fadeOut) { vm.changeSound { it.copy(fadeOut = !it.fadeOut) } }
                }

                Panel.SPEED -> {
                val clip = state.clip ?: return@Column
                Choices {
                    listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f, 4f).forEach { speed ->
                        Pill(Format.times(speed), clip.speed == speed) {
                            vm.changeClip { it.copy(speed = speed) }
                            vm.settle()
                        }
                    }
                }
                Choices {
                    Pill(stringResource(R.string.slow_moment)) { vm.curveSpeed(SpeedCurve.MOMENT) }
                    Pill(stringResource(R.string.get_faster)) { vm.curveSpeed(SpeedCurve.FASTER) }
                    Pill(stringResource(R.string.get_slower)) { vm.curveSpeed(SpeedCurve.SLOWER) }
                    if (clip.speed < 1f) {
                        Pill(stringResource(R.string.smooth_slow), clip.smooth) { vm.changeClip { it.copy(smooth = !it.smooth) } }
                    }
                }
                }

                Panel.STICKERS -> Choices {
                    Stickers.forEach { emoji ->
                        Pill(emoji) {
                            vm.addSticker(emoji)
                            onClose()
                        }
                    }
                }

                Panel.LAYER_SIZE -> {
                    val layer = state.layer ?: return@Column
                    Knob(R.string.size, layer.size, 0.12f..1f, vm::settle) { v ->
                        vm.changeLayer(layer.id, "size") { it.copy(size = v) }
                    }
                }

                Panel.TRANSITION -> Choices {
                    val clip = state.clip ?: return@Choices
                    Transition.entries.forEach { transition ->
                        Pill(stringResource(transition.label()), clip.transition == transition) {
                            vm.changeClip { it.copy(transition = transition) }
                            vm.playTransition()
                        }
                    }
                }

                Panel.FRAMING -> {
                    val clip = state.clip ?: return@Column
                    Knob(R.string.zoom, clip.zoom, 1f..4f, vm::settle) { v -> vm.frameClip(v / clip.zoom, 0f, 0f) }
                    Text(stringResource(R.string.framing_hint), style = MaterialTheme.typography.bodySmall)
                }

                Panel.VOLUME -> {
                    val volume = state.clip?.volume ?: state.sound?.volume ?: state.layer?.volume ?: return@Column
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Slider(
                            value = volume,
                            onValueChange = { v ->
                                vm.changeClip("volume") { it.copy(volume = v) }
                                vm.changeSound("volume") { it.copy(volume = v) }
                                state.layer?.let { layer -> vm.changeLayer(layer.id, "volume") { it.copy(volume = v) } }
                            },
                            onValueChangeFinished = vm::settle,
                            valueRange = 0f..2f,
                            colors = knobColors(),
                            modifier = Modifier.weight(1f),
                        )
                        Text("${(volume * 100).toInt()}%", Modifier.widthIn(min = 56.dp), textAlign = TextAlign.End)
                    }
                    if (volume > 1f) Text(stringResource(R.string.boost_note), style = MaterialTheme.typography.bodySmall)
                }

                Panel.TEXT_STYLE -> {
                    val text = state.text ?: return@Column
                    Choices {
                        TextColors.forEach { color ->
                            val name = stringResource(R.string.color)
                            Box(
                                Modifier
                                    .size(42.dp)
                                    .background(Color(color), AppShapes.circle)
                                    .border(if (text.color == color) 4.dp else 1.dp, Brand.Ink, AppShapes.circle)
                                    .clickable { vm.changeText(text.id) { it.copy(color = color) } }
                                    .semantics { contentDescription = name },
                            )
                        }
                        Pill(stringResource(R.string.background), text.boxed) {
                            vm.changeText(text.id) { it.copy(boxed = !it.boxed) }
                        }
                    }
                    Choices {
                        TextMotion.entries.forEach { motion ->
                            Pill(stringResource(motion.label()), text.motion == motion) {
                                vm.changeText(text.id) { it.copy(motion = motion) }
                            }
                        }
                    }
                    Knob(R.string.size, text.size, 0.04f..0.35f, vm::settle) { v ->
                        vm.changeText(text.id, "size") { it.copy(size = v) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TextDialog(initial: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var value by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.text)) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it.take(200) },
                placeholder = { Text(stringResource(R.string.text_hint)) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            Button(onClick = { onDone(value.trim()) }, enabled = value.isNotBlank()) { Text(stringResource(R.string.done)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
