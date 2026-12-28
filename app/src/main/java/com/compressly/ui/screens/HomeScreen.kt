package com.compressly.ui.screens

import com.compressly.ui.components.tell
import com.compressly.ui.components.NewsHost
import com.compressly.ui.components.arrive
import androidx.compose.foundation.lazy.itemsIndexed
import com.compressly.ui.components.squish
import com.compressly.ui.components.Mascot
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import com.compressly.data.SavedEdit
import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.compressly.BuildConfig
import com.compressly.R
import com.compressly.core.Format
import com.compressly.data.ThumbnailStrip
import com.compressly.domain.CompressJob
import com.compressly.domain.JobStatus
import com.compressly.ui.CompresslyUiState
import com.compressly.ui.components.VideoPoster
import com.compressly.ui.savedText
import com.compressly.ui.theme.AppShapes
import com.compressly.ui.theme.Brand

/** The languages the app is translated into, each under its own name. */
private val Languages = listOf(
    "en" to "English", "pl" to "Polski", "de" to "Deutsch",
    "es" to "Español", "fr" to "Français", "pt" to "Português",
)

@Composable
fun HomeScreen(
    state: CompresslyUiState,
    thumbnails: ThumbnailStrip,
    loading: Boolean,
    saved: List<SavedEdit>,
    message: Int?,
    onMessageShown: () -> Unit,
    onNewEdit: () -> Unit,
    onResume: (String) -> Unit,
    onDeleteSaved: (String) -> Unit,
    onPickVideos: () -> Unit,
    onOpenQueue: () -> Unit,
    onClearFinished: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) {
        if (message != null) {
            snackbar.tell(resources.getString(message), good = false)
            onMessageShown()
        }
    }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    if (settingsOpen) SettingsSheet(onClose = { settingsOpen = false })
    val finished = state.jobs.filter { it.status.isTerminal }
    val active = state.jobs.filter { !it.status.isTerminal }
    val savedBytes = state.jobs.sumOf { if (it.status == JobStatus.COMPLETED) it.savedBytes else 0L }

    Box(Modifier.fillMaxSize().background(Brand.Yellow)) {
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 8.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Compressly", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                    if (state.hasQueue) TextButton(onClick = onOpenQueue) { Text(stringResource(R.string.queue)) }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) LanguageMenu(context)
                    IconButton(onClick = { settingsOpen = true }) {
                        Icon(Icons.Filled.Settings, stringResource(R.string.settings))
                    }
                }
            }
            item {
                Text(
                    stringResource(R.string.home_title),
                    style = MaterialTheme.typography.displayMedium,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp),
                )
                Box(Modifier.fillMaxWidth().height(190.dp).padding(top = 28.dp), Alignment.BottomCenter) { Mascot() }
            }
            item {
                Column(
                    Modifier.fillMaxWidth().background(Brand.Coral).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BigButton(Icons.Filled.ContentCut, R.string.new_edit, R.string.new_edit_text, Brand.Ink, Brand.Cream, onNewEdit)
                    BigButton(Icons.Filled.Compress, R.string.shrink_videos, R.string.shrink_videos_text, Brand.Cream, Brand.Ink, onPickVideos)
                }
            }
            if (saved.isNotEmpty()) {
                item {
                    Text(
                        stringResource(R.string.your_edits),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.fillMaxWidth().background(Brand.Lilac).padding(start = 20.dp, top = 16.dp, bottom = 4.dp),
                    )
                }
                itemsIndexed(saved, key = { _, it -> it.id }) { i, edit ->
                    Surface(onClick = { onResume(edit.id) }, color = Brand.Lilac, modifier = Modifier.animateItem()) {
                        Row(
                            Modifier.arrive(i).fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Surface(shape = AppShapes.medium) {
                                VideoPoster(edit.poster, thumbnails, Modifier.size(width = 84.dp, height = 52.dp))
                            }
                            Column(Modifier.weight(1f)) {
                                Text(edit.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(Format.duration(edit.durationMs), style = MaterialTheme.typography.bodySmall)
                            }
                            IconButton(onClick = { onDeleteSaved(edit.id) }) {
                                Icon(Icons.Filled.Delete, stringResource(R.string.delete))
                            }
                        }
                    }
                }
                item { Spacer(Modifier.fillMaxWidth().height(12.dp).background(Brand.Lilac)) }
            }
            item {
                Column(Modifier.fillMaxWidth().background(Brand.Sky).padding(20.dp)) {
                    val counted by animateFloatAsState(savedBytes.toFloat(), tween(900), label = "saved")
                    Text(Format.bytes(counted.toLong()), style = MaterialTheme.typography.displaySmall)
                    Text(stringResource(R.string.saved_session))
                }
            }
            if (active.isNotEmpty() || finished.isNotEmpty()) {
                item {
                    Row(
                        Modifier.fillMaxWidth().background(Brand.Cream).padding(start = 20.dp, end = 8.dp, top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.recent), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        if (finished.isNotEmpty()) TextButton(onClick = onClearFinished) { Text(stringResource(R.string.clear)) }
                    }
                }
                items(active + finished, key = { it.id }) { job ->
                    Surface(onClick = onOpenQueue, color = Brand.Cream, modifier = Modifier.animateItem()) { JobRow(job, thumbnails) }
                }
                item { Spacer(Modifier.fillMaxWidth().height(12.dp).background(Brand.Cream)) }
            }
            item {
                Text(
                    stringResource(R.string.version, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(20.dp).navigationBarsPadding(),
                )
            }
        }
        if (loading) CircularProgressIndicator(Modifier.align(Alignment.Center))
        NewsHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }
}

@Composable
private fun BigButton(icon: ImageVector, title: Int, text: Int?, color: Color, ink: Color, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        shape = AppShapes.cardLarge,
        color = color,
        contentColor = ink,
        interactionSource = touch,
        modifier = Modifier.fillMaxWidth().squish(touch, 0.96f),
    ) {
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(icon, contentDescription = null, Modifier.size(30.dp))
            Column {
                Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
                if (text != null) Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@androidx.annotation.RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun LanguageMenu(context: Context) {
    var open by remember { mutableStateOf(false) }
    fun set(locales: LocaleList) {
        open = false
        context.getSystemService(LocaleManager::class.java)?.applicationLocales = locales
    }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.Language, stringResource(R.string.language)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.phone_language)) },
                onClick = { set(LocaleList.getEmptyLocaleList()) },
            )
            Languages.forEach { (tag, name) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { set(LocaleList.forLanguageTags(tag)) })
            }
        }
    }
}

@Composable
private fun JobRow(job: CompressJob, thumbnails: ThumbnailStrip) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Surface(shape = AppShapes.medium) {
            VideoPoster(uri = job.video.uri, strip = thumbnails, modifier = Modifier.size(width = 84.dp, height = 52.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(job.outputName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                when (job.status) {
                    JobStatus.QUEUED -> stringResource(R.string.waiting)
                    JobStatus.RUNNING -> Format.percent(job.progress)
                    JobStatus.COMPLETED -> Format.bytes(job.result?.sizeBytes ?: 0L) +
                        if (job.savedFraction > 0.005f) "  \u00B7  " + savedText(job.savedFraction) else ""
                    JobStatus.FAILED -> job.error ?: stringResource(R.string.failed)
                    JobStatus.CANCELLED -> stringResource(R.string.cancelled)
                },
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
            )
        }
    }
}
