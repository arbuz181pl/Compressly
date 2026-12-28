package com.compressly.ui.components

import androidx.compose.ui.platform.LocalContext
import com.compressly.core.Feel
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.compressly.ui.theme.Brand
import kotlinx.coroutines.delay

/** A message in the app; the mascot is happy or worried about it. */
private class News(override val message: String, override val actionLabel: String?, val good: Boolean) : SnackbarVisuals {
    override val withDismissAction = false
    override val duration = if (actionLabel == null) SnackbarDuration.Short else SnackbarDuration.Long
}

suspend fun SnackbarHostState.tell(message: String, good: Boolean, action: String? = null): SnackbarResult =
    showSnackbar(News(message, action, good))

/** Springs messages in from below with the mascot, and buzzes differently for good and bad news. */
@Composable
fun NewsHost(state: SnackbarHostState, modifier: Modifier = Modifier) {
    val current = state.currentSnackbarData
    LaunchedEffect(current) {
        current ?: return@LaunchedEffect
        delay(if (current.visuals.duration == SnackbarDuration.Long) 7_000 else 4_000)
        current.dismiss()
    }
    AnimatedContent(
        targetState = current,
        modifier = modifier,
        transitionSpec = {
            (slideInVertically(spring<IntOffset>(0.58f, 340f)) { it * 2 } + scaleIn(spring(0.6f, 340f), 0.8f) + fadeIn(tween(120)))
                .togetherWith(slideOutVertically(tween(220)) { it } + scaleOut(tween(220), 0.9f) + fadeOut(tween(180)))
        },
        contentAlignment = Alignment.BottomCenter,
        label = "news",
    ) { data ->
        if (data == null) return@AnimatedContent Spacer(Modifier.width(1.dp))
        val good = (data.visuals as? News)?.good ?: true
        val context = LocalContext.current
        val shake = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            // Good news buzzes through the mascot's jump.
            if (good) return@LaunchedEffect
            // Once it has arrived, it shakes its head; the hand feels the same shake.
            delay(160)
            Feel.PROBLEM.play(context)
            shake.animateTo(0f, spring(dampingRatio = 0.18f, stiffness = 900f), initialVelocity = 260f)
        }
        Row(
            Modifier
                .padding(16.dp)
                .widthIn(max = 520.dp)
                .graphicsLayer { translationX = shake.value.dp.toPx() }
                .shadow(8.dp, RoundedCornerShape(28.dp))
                .background(Brand.Cream, RoundedCornerShape(28.dp))
                .padding(start = 16.dp, top = 12.dp, end = 12.dp, bottom = 12.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Mascot(Modifier.width(52.dp), cheer = if (good) 1 else 0, worried = !good)
            Text(
                data.visuals.message,
                Modifier.weight(1f, fill = false).padding(horizontal = 14.dp),
                style = MaterialTheme.typography.titleSmall,
                color = Brand.Ink,
            )
            data.visuals.actionLabel?.let { label ->
                TextButton(onClick = data::performAction) { Text(label) }
            }
        }
    }
}
