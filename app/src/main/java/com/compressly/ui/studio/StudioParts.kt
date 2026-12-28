package com.compressly.ui.studio

import com.compressly.ui.components.tapSparks
import com.compressly.ui.components.InfoTip
import com.compressly.ui.components.squish
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateColorAsState
import com.compressly.domain.Transition
import com.compressly.domain.TextMotion
import com.compressly.domain.ExportKind
import com.compressly.domain.Backdrop
import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.compressly.R
import com.compressly.core.Format
import com.compressly.domain.CompressionPreset
import com.compressly.domain.Look
import com.compressly.domain.ResolutionOption
import com.compressly.domain.SizeFit
import com.compressly.domain.VideoCodec
import com.compressly.ui.label
import com.compressly.ui.qualityHint
import com.compressly.ui.savedText
import com.compressly.ui.theme.AppShapes
import com.compressly.ui.theme.Brand
import kotlin.math.roundToInt

@StringRes
internal fun Look.label(): Int = when (this) {
    Look.NONE -> R.string.look_none
    Look.VIVID -> R.string.look_vivid
    Look.WARM -> R.string.look_warm
    Look.COOL -> R.string.look_cool
    Look.FADED -> R.string.look_faded
    Look.MONO -> R.string.look_mono
}

@StringRes
internal fun Transition.label(): Int = when (this) {
    Transition.NONE -> R.string.look_none
    Transition.DISSOLVE -> R.string.tr_dissolve
    Transition.BLACK -> R.string.tr_black
    Transition.WHITE -> R.string.tr_white
    Transition.SLIDE -> R.string.tr_slide
    Transition.WIPE -> R.string.tr_wipe
    Transition.CIRCLE -> R.string.tr_circle
}

@StringRes
internal fun Backdrop.label(): Int = when (this) {
    Backdrop.BLACK -> R.string.black_bars
    Backdrop.BLUR -> R.string.blur_bars
    Backdrop.CROP -> R.string.fill_crop
}

@StringRes
internal fun TextMotion.label(): Int = when (this) {
    TextMotion.NONE -> R.string.motion_none
    TextMotion.FADE -> R.string.motion_fade
    TextMotion.RISE -> R.string.motion_rise
    TextMotion.POP -> R.string.motion_pop
}

@Composable
internal fun Modifier.verticalScrollState(): Modifier = verticalScroll(rememberScrollState())

@Composable
internal fun knobColors() = SliderDefaults.colors(
    thumbColor = Brand.Coral,
    activeTrackColor = Brand.Coral,
    inactiveTrackColor = Brand.Lilac,
)

/** A row of options that scrolls sideways when it does not fit. */
@Composable
internal fun Choices(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
internal fun Pill(text: String, selected: Boolean = false, icon: ImageVector? = null, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val back by animateColorAsState(if (selected) Brand.Ink else Brand.Lilac, label = "pill")
    val ink by animateColorAsState(if (selected) Brand.Cream else Brand.Ink, label = "pillInk")
    Surface(
        onClick = onClick,
        shape = AppShapes.pill,
        color = back,
        contentColor = ink,
        interactionSource = touch,
        modifier = Modifier.squish(touch, 0.92f),
    ) {
        Row(
            Modifier.heightIn(min = 46.dp).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (icon != null) Icon(icon, contentDescription = null, Modifier.size(22.dp))
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
internal fun Knob(
    @StringRes label: Int,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onFinished: () -> Unit,
    onChange: (Float) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.width(104.dp), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = onFinished,
            valueRange = range,
            colors = knobColors(),
            modifier = Modifier.weight(1f),
        )
    }
}

/** A small heading with an "i" that explains it. */
@Composable
private fun Titled(title: String, help: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(title, style = MaterialTheme.typography.titleSmall)
    InfoTip(title, help, Modifier.padding(start = 4.dp))
}

private val LIMITS_MB = listOf(8, 10, 20, 25, 50, 100)

/** Size and quality choices shown before a project is saved. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExportSheet(state: StudioState, vm: StudioViewModel, onDismiss: () -> Unit, onExport: () -> Unit) {
    val settings = state.settings
    val project = state.project
    val limit = settings.targetBytes
    val size by animateFloatAsState(
        state.estimatedBytes.toFloat(),
        spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessLow),
        label = "size",
    )
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Brand.Cream,
    ) {
        Column(
            Modifier.tapSparks().verticalScrollState().animateContentSize().padding(horizontal = 20.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Choices {
                Pill(stringResource(R.string.kind_video), state.kind.isVideo) { if (!state.kind.isVideo) vm.setKind(ExportKind.MP4) }
                Pill(stringResource(R.string.kind_sound), state.kind.isSound) { if (!state.kind.isSound) vm.setKind(ExportKind.M4A) }
                Pill(stringResource(R.string.kind_gif), state.kind == ExportKind.GIF) { vm.setKind(ExportKind.GIF) }
            }
            if (state.kind != ExportKind.GIF) {
                Titled(stringResource(R.string.file_type), stringResource(R.string.help_file_type))
                Choices {
                    ExportKind.entries.filter { it.isVideo == state.kind.isVideo && it.isSound == state.kind.isSound }.forEach { kind ->
                        Pill(kind.label, state.kind == kind) { vm.setKind(kind) }
                    }
                }
            }
            if (state.kind == ExportKind.WEBM) Text(stringResource(R.string.webm_note))
            if (state.kind.isSound && !project.hasSound) Text(stringResource(R.string.nothing_to_hear))
            if (state.kind == ExportKind.GIF) Text(stringResource(R.string.gif_note))
            if (state.kind.isVideo) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(Format.bytes(size.toLong().coerceAtLeast(0L)), style = MaterialTheme.typography.displaySmall)
                Column(Modifier.padding(bottom = 5.dp)) {
                    val (w, h) = project.outputSize(settings)
                    val source = project.sourceBytes
                    val saved = if (source <= 0L) 0f else 1f - state.estimatedBytes.toFloat() / source
                    Text(
                        if (saved > 0.01f) savedText(saved) else stringResource(R.string.estimated_result),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Text("$w × $h, ${Format.duration(project.durationMs)}", style = MaterialTheme.typography.bodySmall)
                }
            }
            LinearProgressIndicator(
                progress = { (size / (limit ?: SizeFit.DISCORD_FREE_BYTES)).coerceIn(0f, 1f) },
                color = Brand.Coral,
                trackColor = Brand.Lilac,
                modifier = Modifier.fillMaxWidth().height(12.dp),
            )
            Text(
                when {
                    settings.cannotFit -> stringResource(
                        R.string.too_long_trim_to,
                        Format.duration(SizeFit.maxDurationMs(limit ?: 0L, settings.keepAudio && project.hasSound)),
                    )
                    limit != null -> stringResource(R.string.fits_limit, limit / 1_000_000)
                    state.estimatedBytes <= SizeFit.DISCORD_FREE_BYTES -> stringResource(R.string.under_discord)
                    else -> stringResource(R.string.over_discord)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (settings.cannotFit) MaterialTheme.colorScheme.error else Brand.Ink,
            )
            Titled(stringResource(R.string.preset), stringResource(R.string.help_preset))
            Choices {
                CompressionPreset.entries.forEach { preset ->
                    Pill(stringResource(preset.label()), limit == null && state.preset == preset) { vm.applyPreset(preset) }
                }
            }
            Titled(stringResource(R.string.size_limit), stringResource(R.string.help_limit))
            Choices {
                LIMITS_MB.forEach { mb ->
                    val bytes = mb * 1_000_000L
                    val name = if (bytes == SizeFit.DISCORD_FREE_BYTES) stringResource(R.string.fit_discord, mb) else "$mb MB"
                    Pill(name, limit == bytes) { vm.setLimit(bytes) }
                }
            }
            if (limit == null && state.preset == CompressionPreset.CUSTOM) {
                Titled("CRF ${settings.crf}: ${stringResource(qualityHint(settings.crf))}", stringResource(R.string.help_crf))
                Slider(
                    value = settings.crf.toFloat(),
                    onValueChange = { v -> vm.changeSettings { it.copy(crf = v.roundToInt()) } },
                    valueRange = 16f..38f,
                    colors = knobColors(),
                )
                Choices {
                    ResolutionOption.entries
                        .filter { it.maxHeight == null || it.maxHeight <= project.asVideo().height }
                        .forEach { option ->
                            Pill(
                                if (option.maxHeight == null) stringResource(R.string.original) else option.label,
                                settings.resolution == option,
                            ) { vm.changeSettings { it.copy(resolution = option) } }
                        }
                }
                if (state.kind != ExportKind.WEBM) Titled(stringResource(R.string.codec), stringResource(R.string.help_codec))
                if (state.kind != ExportKind.WEBM) Choices {
                    VideoCodec.entries.forEach { codec ->
                        Pill(codec.shortLabel, settings.codec == codec) { vm.changeSettings { it.copy(codec = codec) } }
                    }
                }
            }
            }
            OutlinedTextField(
                value = state.name,
                onValueChange = vm::setName,
                singleLine = true,
                label = { Text(stringResource(R.string.saved_as)) },
                supportingText = { Text("${state.kind.label}, ${state.kind.folder}/Compressly") },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = onExport,
                enabled = state.canExport,
                shape = AppShapes.pill,
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp).height(60.dp),
            ) { Text(stringResource(if (state.kind.isVideo) R.string.save_video else R.string.save), style = MaterialTheme.typography.titleMedium) }
        }
    }
}
