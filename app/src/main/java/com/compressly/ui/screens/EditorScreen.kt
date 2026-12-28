package com.compressly.ui.screens

import com.compressly.ui.studio.Pill
import com.compressly.ui.studio.Choices
import com.compressly.domain.ExportKind
import com.compressly.ui.studio.knobColors
import com.compressly.ui.theme.Brand
import com.compressly.ui.savedText
import com.compressly.ui.qualityHint
import com.compressly.ui.blurb
import com.compressly.ui.labelRes
import com.compressly.ui.label
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalResources
import com.compressly.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.compressly.ui.theme.AppShapes
import com.compressly.core.Format
import com.compressly.data.ThumbnailStrip
import com.compressly.domain.CompressionPreset
import com.compressly.domain.EncoderSettings
import com.compressly.domain.ResolutionOption
import com.compressly.domain.SizeFit
import com.compressly.domain.SpeedPreset
import com.compressly.domain.TrimRange
import com.compressly.domain.VideoCodec
import com.compressly.domain.VideoInfo
import com.compressly.ui.CompresslyUiState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import com.compressly.ui.components.InfoTip
import com.compressly.ui.components.PlayPauseOverlay
import com.compressly.ui.components.VideoPreview
import com.compressly.ui.components.TrimTimeline
import com.compressly.ui.components.VideoFrame

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EditorScreen(
    state: CompresslyUiState,
    thumbnails: ThumbnailStrip,
    onBack: () -> Unit,
    onTrimChange: (TrimRange) -> Unit,
    onScrub: (Long) -> Unit,
    onPreset: (CompressionPreset) -> Unit,
    onToggleDiscordLimit: () -> Unit,
    onSettingsChange: ((EncoderSettings) -> EncoderSettings) -> Unit,
    onNameChange: (String) -> Unit,
    onKind: (ExportKind) -> Unit,
    onTogglePlay: () -> Unit,
    onPlayingChange: (Boolean) -> Unit,
    onPreviewFailed: () -> Unit,
    onQueue: () -> Unit,
    onOpenStudio: () -> Unit,
) {
    val video = state.editorVideo ?: return
    val resources = LocalResources.current
    val original = stringResource(R.string.original)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(video.shortName, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                actions = {
                    TextButton(onClick = onOpenStudio) { Text(stringResource(R.string.open_studio)) }
                },
            )
        },
        containerColor = Brand.Sky,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onQueue,
                modifier = Modifier.navigationBarsPadding(),
                shape = AppShapes.pill,
                containerColor = Brand.Coral,
                contentColor = Brand.Ink,
                expanded = true,
                icon = { Icon(Icons.Filled.Compress, contentDescription = null) },
                text = { Text(stringResource(if (state.settings.cannotFit) R.string.too_long_discord else R.string.compress)) },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(4.dp))

            Box(
                Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(AppShapes.cardLarge)
                    .clickable(onClick = onTogglePlay),
            ) {
                if (state.previewFailed) {
                    // Playback unsupported for this codec: fall back to a still frame.
                    VideoFrame(
                        uri = video.uri,
                        timeMs = state.playheadMs,
                        strip = thumbnails,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                        targetWidthDp = 640,
                        targetHeightDp = 360,
                    )
                } else {
                    VideoPreview(
                        uri = video.uri,
                        trim = state.trim,
                        isPlaying = state.isPlaying,
                        seekToMs = state.playheadMs,
                        onPositionChange = onScrub,
                        onPlayingChange = onPlayingChange,
                        onFailure = onPreviewFailed,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                PlayPauseOverlay(
                    isPlaying = state.isPlaying || state.previewFailed,
                    onToggle = onTogglePlay,
                    modifier = Modifier.fillMaxSize(),
                )

                // Time readout, so the preview and the trim values never disagree.
                Surface(
                    shape = AppShapes.pill,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.scrim
                        .copy(alpha = 0.6f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp),
                ) {
                    Text(
                        Format.preciseDuration(state.playheadMs),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        color = androidx.compose.ui.graphics.Color.White,
                        style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                    )
                }
            }

            // ---- Trim -------------------------------------------------------------
            SectionTitle(stringResource(R.string.trim))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TimeLabel(stringResource(R.string.trim_in), state.trim.startMs)
                TimeLabel(stringResource(R.string.trim_out), state.trim.endMs)
                TimeLabel(stringResource(R.string.length), state.trim.durationMs, emphasise = true)
            }

            TrimTimeline(
                uri = video.uri,
                totalDurationMs = video.durationMs,
                trim = state.trim,
                playheadMs = state.playheadMs,
                strip = thumbnails,
                onTrimChange = onTrimChange,
                onScrub = onScrub,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(
                    onClick = {
                        onTrimChange(TrimRange(0L, video.durationMs.coerceAtMost(15_000L)))
                    },
                    label = { Text(stringResource(R.string.first_15)) },
                )
                AssistChip(
                    onClick = { onTrimChange(TrimRange.full(video.durationMs)) },
                    label = { Text(stringResource(R.string.whole_clip)) },
                )
            }

            HorizontalDivider()

            // ---- Preset -----------------------------------------------------------
            SectionTitle(stringResource(R.string.preset), stringResource(R.string.help_preset))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                CompressionPreset.entries.forEachIndexed { index, preset ->
                    SegmentedButton(
                        selected = state.activePreset == preset,
                        onClick = { onPreset(preset) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = CompressionPreset.entries.size,
                        ),
                    ) {
                        Text(stringResource(preset.label()), maxLines = 1)
                    }
                }
            }
            val discordLimit = state.settings.targetBytes
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilterChip(
                    selected = discordLimit != null,
                    onClick = onToggleDiscordLimit,
                    label = { Text(stringResource(R.string.fit_discord, 20)) },
                )
                InfoTip(title = stringResource(R.string.fit_discord, 20), text = stringResource(R.string.help_discord))
            }
            Text(
                when {
                    discordLimit == null -> stringResource(state.activePreset.blurb())
                    state.settings.cannotFit -> {
                        val max = SizeFit.maxDurationMs(
                            discordLimit,
                            withAudio = state.settings.keepAudio && video.hasAudio,
                        )
                        stringResource(R.string.too_long_trim_to, Format.duration(max))
                    }
                    else -> stringResource(
                        R.string.limit_quality,
                        state.settings.resolution.label,
                        state.settings.videoBitrateKbps ?: 0,
                    )
                },
                color = if (state.settings.cannotFit) {
                    androidx.compose.material3.MaterialTheme.colorScheme.error
                } else {
                    Color.Unspecified
                },
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            )

            // ---- Quality ----------------------------------------------------------
            SectionTitle(stringResource(R.string.quality), stringResource(R.string.help_crf))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("CRF", style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
                    InfoTip(title = "CRF", text = stringResource(R.string.help_crf))
                }
                Text(
                    if (state.settings.targetBytes != null) stringResource(R.string.auto) else "${state.settings.crf}",
                    fontWeight = FontWeight.Bold,
                )
            }
            Slider(
                value = state.settings.crf.toFloat(),
                onValueChange = { value -> onSettingsChange { current -> current.copy(crf = value.toInt()) } },
                valueRange = 16f..38f,
                colors = knobColors(),
            )
            Text(
                if (state.settings.targetBytes != null) {
                    stringResource(R.string.slider_manual)
                } else {
                    stringResource(qualityHint(state.settings.crf))
                },
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            )

            // ---- Encoder options --------------------------------------------------
            SectionTitle(stringResource(R.string.encoder))
            OptionDropdown(
                label = stringResource(R.string.codec),
                value = state.settings.codec.label,
                options = VideoCodec.entries,
                optionLabel = { it.label },
                onSelect = { codec -> onSettingsChange { current -> current.copy(codec = codec) } },
                help = stringResource(R.string.help_codec),
            )
            OptionDropdown(
                label = stringResource(R.string.resolution),
                value = if (state.settings.resolution.maxHeight == null) original else state.settings.resolution.label,
                options = ResolutionOption.entries,
                optionLabel = { if (it.maxHeight == null) original else it.label },
                // Never offer a cap larger than the source; upscaling only wastes bytes.
                enabledOptions = ResolutionOption.entries.filter { candidate ->
                    candidate.maxHeight == null || video.shortSide <= candidate.maxHeight
                },
                onSelect = { option -> onSettingsChange { current -> current.copy(resolution = option) } },
                help = stringResource(R.string.help_resolution),
            )
            OptionDropdown(
                label = stringResource(R.string.encoder_speed),
                value = stringResource(state.settings.speed.labelRes()),
                options = SpeedPreset.entries,
                optionLabel = { resources.getString(it.labelRes()) },
                onSelect = { speed -> onSettingsChange { current -> current.copy(speed = speed) } },
                help = stringResource(R.string.help_speed),
            )

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            stringResource(R.string.keep_audio),
                            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                        )
                        InfoTip(title = stringResource(R.string.sound), text = stringResource(R.string.help_audio))
                    }
                    Text(
                        "${state.settings.audioBitrateKbps} kbps AAC",
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(
                    checked = state.settings.keepAudio,
                    onCheckedChange = { keep -> onSettingsChange { current -> current.copy(keepAudio = keep) } },
                )
            }

            HorizontalDivider()

            // ---- File type
            SectionTitle(stringResource(R.string.file_type), stringResource(R.string.help_file_type))
            Choices {
                ExportKind.entries.filter { it.isVideo || (it.isSound && video.hasAudio) }.forEach { kind ->
                    Pill(kind.label, state.kind == kind) { onKind(kind) }
                }
            }
            if (state.kind.isSound) Text(stringResource(R.string.only_sound_note))
            if (state.kind == ExportKind.WEBM) Text(stringResource(R.string.webm_note))

            HorizontalDivider()

            // ---- Output name -----------------------------------------------------
            SectionTitle(stringResource(R.string.file_name))
            OutlinedTextField(
                value = state.outputName,
                onValueChange = onNameChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(stringResource(R.string.saved_as)) },
                supportingText = { Text("${state.kind.label}, ${state.kind.folder}/Compressly") },
                trailingIcon = {
                    if (state.outputName.isNotEmpty()) {
                        IconButton(onClick = { onNameChange("") }) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.clear))
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            )

            HorizontalDivider()

            // ---- Result -----------------------------------------------------------
            EstimateCard(
                state = state,
                video = video,
            )

            Spacer(Modifier.height(96.dp))
        }
    }
}

@Composable
private fun SectionTitle(text: String, help: String? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text,
            style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        if (help != null) {
            InfoTip(title = text, text = help)
        }
    }
}

@Composable
private fun TimeLabel(label: String, ms: Long, emphasise: Boolean = false) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            label,
            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
        )
        Text(
            Format.preciseDuration(ms),
            style = if (emphasise) {
                androidx.compose.material3.MaterialTheme.typography.titleMedium
            } else {
                androidx.compose.material3.MaterialTheme.typography.bodyMedium
            },
            fontWeight = if (emphasise) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

@Composable
private fun <T> OptionDropdown(
    label: String,
    value: String,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    help: String? = null,
    enabledOptions: List<T> = options,
) {
    var expanded by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxWidth()) {
        Surface(
            onClick = { expanded = true },
            shape = AppShapes.medium,
            color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(label, style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
                    if (help != null) InfoTip(title = label, text = help)
                }
                Text(
                    value,
                    fontWeight = FontWeight.SemiBold,
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            enabledOptions.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun EstimateCard(state: CompresslyUiState, video: VideoInfo) {
    val trimmedSource = com.compressly.domain.SizeEstimator.trimmedSourceBytes(video, state.trim)
    val savings = 1f - (state.estimatedBytes.toFloat() / trimmedSource.coerceAtLeast(1L))

    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        stringResource(R.string.estimated_result),
                        style = androidx.compose.material3.MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    InfoTip(title = stringResource(R.string.estimated_result), text = stringResource(R.string.help_estimate))
                }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                LabelledValue(stringResource(R.string.original), Format.bytes(trimmedSource))
                LabelledValue(stringResource(R.string.estimated), Format.bytes(state.estimatedBytes))
            }
            if (savings > 0.01f) {
                Surface(
                    shape = AppShapes.pill,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        savedText(savings),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.SemiBold,
                        style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                    )
                }
            } else if (savings < -0.02f) {
                // Re-encoding an already-compressed clip usually makes it bigger. Say so
                // rather than letting the user discover it after waiting for the encode.
                Surface(
                    shape = AppShapes.pill,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.errorContainer,
                ) {
                    Text(
                        stringResource(R.string.may_grow),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onErrorContainer,
                        fontWeight = FontWeight.SemiBold,
                        style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                    )
                }
                Text(
                    stringResource(R.string.may_grow_tip),
                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                )
            }
            Text(
                stringResource(R.string.estimate_note),
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun LabelledValue(label: String, value: String) {
    Column {
        Text(label, style = androidx.compose.material3.MaterialTheme.typography.labelSmall)
        Text(value, style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
    }
}
