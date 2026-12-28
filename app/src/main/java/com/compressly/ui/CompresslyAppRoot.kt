package com.compressly.ui

import com.compressly.core.Feel
import com.compressly.ui.components.tell
import com.compressly.ui.components.NewsHost
import androidx.compose.foundation.layout.navigationBarsPadding
import kotlinx.coroutines.launch
import com.compressly.domain.JobStatus
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarHostState
import com.compressly.ui.components.tapSparks
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.AnimatedContent
import com.compressly.ui.studio.StudioViewModel
import com.compressly.ui.studio.StudioScreen
import com.compressly.R
import androidx.compose.ui.res.stringResource
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.compose.BackHandler
import android.net.Uri
import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.compressly.ui.theme.AppShapes
import com.compressly.CompresslyApp
import com.compressly.ui.screens.EditorScreen
import com.compressly.ui.screens.HomeScreen
import com.compressly.ui.screens.PickerScreen
import com.compressly.ui.screens.QueueScreen
import com.compressly.ui.theme.CompresslyTheme

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CompresslyRoot(
    incoming: List<Uri> = emptyList(),
    onIncomingHandled: () -> Unit = {},
    showQueue: Boolean = false,
    onQueueShown: () -> Unit = {},
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val thumbnails = (context.applicationContext as CompresslyApp).thumbnails
    val viewModel: CompresslyViewModel = viewModel()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val studio: StudioViewModel = viewModel()
    val studioState by studio.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val videoPermission = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = viewModel::onVideoPermissionResult,
    )

    val notificationPermission = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        // Progress is still visible in-app; notifications are a convenience, not a gate.
        onResult = { granted -> viewModel.onNotificationPermissionResult(granted) },
    )

    // Ask only when there is progress to show, not on first launch.
    LaunchedEffect(state.screen) {
        if (state.screen == Screen.QUEUE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val requestVideoPermission = {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_VIDEO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        videoPermission.launch(permission)
    }

    val pickForStudio = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(),
        onResult = { uris -> studio.start(uris, viewModel::openStudio) },
    )

    // Videos sent here from the gallery or another app open straight in the studio.
    LaunchedEffect(incoming) {
        if (incoming.isNotEmpty()) {
            onIncomingHandled()
            studio.start(incoming, viewModel::openStudio)
        }
    }

    // A tapped notification leads to the list of finished videos.
    LaunchedEffect(showQueue) {
        if (showQueue) {
            viewModel.goQueue()
            onQueueShown()
        }
    }

    // Away from the list, a video that finished or failed is announced at the bottom.
    val news = remember { SnackbarHostState() }
    val finished = state.jobs.filter { it.status == JobStatus.COMPLETED || it.status == JobStatus.FAILED }
    var known by remember { mutableStateOf(finished.map { it.id }.toSet()) }
    LaunchedEffect(finished.map { it.id }) {
        val fresh = finished.filter { it.id !in known }
        known = finished.map { it.id }.toSet()
        val job = fresh.lastOrNull() ?: return@LaunchedEffect
        if (state.screen == Screen.QUEUE) {
            // The list shows the reason itself; its mascot buzzes for a saved video.
            if (job.error != null) Feel.PROBLEM.play(context)
            return@LaunchedEffect
        }
        val text = job.error ?: resources.getString(R.string.saved_as_name, job.outputName)
        // In its own scope, so the next change of the list does not cut the message short.
        scope.launch {
            val tapped = news.tell(text, good = job.error == null, action = resources.getString(R.string.show))
            if (tapped == SnackbarResult.ActionPerformed) viewModel.goQueue()
        }
    }

    BackHandler(enabled = state.screen != Screen.HOME && state.screen != Screen.STUDIO, onBack = viewModel::back)

    // The studio uses the system picker, so only the bulk list needs access to the library.
    if (state.screen == Screen.PICKER && !state.hasVideoPermission) {
        PermissionGate(onRequest = requestVideoPermission)
        return
    }

    CompresslyTheme { Box {
        AnimatedContent(
            targetState = state.screen,
            modifier = Modifier.tapSparks(),
            transitionSpec = {
                // Forward comes in from the right, going home slides back out.
                val way = if (targetState == Screen.HOME) -1 else 1
                val move = spring<IntOffset>(dampingRatio = 0.86f, stiffness = 420f)
                (slideInHorizontally(move) { it / 3 * way } + fadeIn(tween(220)))
                    .togetherWith(slideOutHorizontally(move) { -it / 5 * way } + fadeOut(tween(160)))
            },
            label = "screen",
        ) { screen -> when (screen) {
            Screen.HOME -> HomeScreen(
                state = state,
                thumbnails = thumbnails,
                loading = studioState.loading,
                saved = studioState.saved,
                message = studioState.message,
                onMessageShown = studio::messageShown,
                onNewEdit = {
                    pickForStudio.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                    )
                },
                onResume = { studio.resume(it, viewModel::openStudio) },
                onDeleteSaved = studio::deleteSaved,
                onPickVideos = viewModel::openPicker,
                onOpenQueue = viewModel::goQueue,
                onClearFinished = viewModel::clearFinished,
            )

            Screen.STUDIO -> StudioScreen(
                vm = studio,
                state = studioState,
                thumbnails = thumbnails,
                onClose = viewModel::goHome,
                onExported = viewModel::goQueue,
            )

            Screen.PICKER -> PickerScreen(
                state = state,
                thumbnails = thumbnails,
                onBack = viewModel::back,
                onToggleSelection = viewModel::toggleSelection,
                onOpenEditor = viewModel::openEditor,
                onQueueSelected = viewModel::enqueueSelection,
                onClearSelection = viewModel::clearSelection,
            )

            Screen.EDITOR -> EditorScreen(
                state = state,
                thumbnails = thumbnails,
                onBack = viewModel::back,
                onTrimChange = viewModel::setTrim,
                onScrub = viewModel::setPlayhead,
                onPreset = viewModel::applyPreset,
                onToggleDiscordLimit = viewModel::toggleDiscordLimit,
                onSettingsChange = viewModel::updateSettings,
                onNameChange = viewModel::setOutputName,
                onKind = viewModel::setKind,
                onTogglePlay = viewModel::togglePlay,
                onPlayingChange = viewModel::setPlaying,
                onPreviewFailed = viewModel::onPreviewFailed,
                onQueue = viewModel::enqueueEditorJob,
                onOpenStudio = {
                    state.editorVideo?.let { studio.start(it, state.trim, viewModel::openStudio) }
                },
            )

            Screen.QUEUE -> QueueScreen(
                state = state,
                thumbnails = thumbnails,
                onBack = viewModel::back,
                onDismiss = viewModel::dismissJob,
                onRetry = viewModel::retryJob,
                onClearFinished = viewModel::clearFinished,
                onShare = { job ->
                    job.result?.let { result -> shareVideo(context, viewModel.shareIntent(result.uri, job.kind.mime)) }
                },
                onDelete = { job ->
                    job.result?.let { result ->
                        viewModel.deleteResult(result.uri)
                        viewModel.dismissJob(job.id)
                    }
                },
                onDeleteMany = viewModel::deleteResults,
            )
        } }
        NewsHost(news, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp))
    } }
}

/** Shown until the user grants access to the video library. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PermissionGate(onRequest: () -> Unit) {
    CompresslyTheme {
        Scaffold(
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = onRequest,
                    shape = AppShapes.pill,
                    expanded = true,
                    icon = { Icon(Icons.Filled.VideoLibrary, contentDescription = null) },
                    text = { Text(stringResource(R.string.allow_access)) },
                )
            },
        ) { padding ->
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Filled.VideoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                    )
                    Text(
                        text = stringResource(R.string.needs_access),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 16.dp),
                    )
                }
            }
        }
    }
}

private fun shareVideo(context: Context, intent: Intent) {
    val chooser = Intent.createChooser(intent, context.getString(R.string.share))
    // The chooser is launched from a non-Activity context in some entry paths.
    if (context !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(chooser)
}
