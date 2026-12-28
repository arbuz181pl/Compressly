package com.compressly.ui.components

import androidx.compose.ui.platform.LocalContext
import com.compressly.core.Feel
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import kotlin.math.sin
import kotlin.math.cos
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import com.compressly.R
import com.compressly.ui.theme.Brand
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

/** Gives way a little under the finger and springs back. */
@Composable
fun Modifier.squish(source: InteractionSource, pressed: Float = 0.94f): Modifier {
    val down by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (down) pressed else 1f,
        spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow),
        label = "squish",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Floats up into place the first time it is shown; neighbours follow one another. */
@Composable
fun Modifier.arrive(index: Int = 0): Modifier {
    var seen by rememberSaveable { mutableStateOf(false) }
    val shown = remember { Animatable(if (seen) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!seen) {
            delay(index.coerceIn(0, 8) * 38L)
            seen = true
        }
        shown.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 320f))
    }
    return graphicsLayer {
        alpha = shown.value.coerceIn(0f, 1f)
        translationY = (1f - shown.value) * 26.dp.toPx()
    }
}

private val SparkColors = listOf(Brand.Coral, Brand.Cream, Brand.Ink, Brand.Sky)

private class Spark(val at: Offset, val turn: Float) {
    val life = Animatable(0f)
}

/**
 * A small burst and a light buzz where a button was tapped. It only watches touches and never takes them, and
 * stays quiet for scrolling and for taps on things that do nothing.
 */
@Composable
fun Modifier.tapSparks(): Modifier {
    val sparks = remember { mutableStateListOf<Spark>() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return this
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
                val taken = down.isConsumed
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val finger = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                    if ((finger.position - down.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
                    if (!finger.pressed) {
                        if (!taken && !finger.isConsumed) return@awaitEachGesture
                        val spark = Spark(finger.position, Random.nextFloat() * 6.28f)
                        sparks += spark
                        Feel.TAP.play(context)
                        scope.launch {
                            spark.life.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
                            sparks -= spark
                        }
                        return@awaitEachGesture
                    }
                }
            }
        }
        .drawWithContent {
            drawContent()
            sparks.forEach { spark ->
                val t = spark.life.value
                val fade = 1f - t
                drawCircle(
                    Brand.Cream.copy(alpha = 0.9f * fade),
                    radius = (10 + 24 * t).dp.toPx(),
                    center = spark.at,
                    style = Stroke((5f * fade).dp.toPx()),
                )
                repeat(8) { i ->
                    val angle = spark.turn + i * 0.785f
                    val far = (16 + (if (i % 2 == 0) 32 else 22) * t).dp.toPx()
                    drawCircle(
                        SparkColors[i % SparkColors.size],
                        radius = ((if (i % 2 == 0) 4.5f else 3f) * fade).dp.toPx(),
                        center = spark.at + Offset(cos(angle) * far, sin(angle) * far),
                    )
                }
            }
        }
}

/** Pops in at its place, for things the user has just added. */
@Composable
fun Modifier.popIn(): Modifier {
    val size = remember { Animatable(0.7f) }
    LaunchedEffect(Unit) { size.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 420f)) }
    return graphicsLayer {
        scaleX = size.value
        scaleY = size.value
    }
}

/** The clip character: breathes, blinks now and then, and hops when tapped or when [cheer] grows; then its eyes turn into hearts. When [worried] it frowns. */
@Composable
fun Mascot(modifier: Modifier = Modifier, cheer: Int = 0, worried: Boolean = false) {
    val worry by animateFloatAsState(if (worried) 1f else 0f, spring(0.5f, 300f), label = "worry")
    val breath = remember { Animatable(0f) }
    val lids = remember { Animatable(1f) }
    val hop = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    suspend fun jump() {
        hop.animateTo(1f, tween(170))
        hop.animateTo(0f, spring(dampingRatio = 0.35f, stiffness = 380f))
    }
    val love = remember { Animatable(0f) }
    val context = LocalContext.current
    LaunchedEffect(cheer) {
        if (cheer > 0) {
            Feel.SAVED.play(context)
            launch { love.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 300f)) }
            repeat(2) { jump() }
            delay(2200)
            love.animateTo(0f, tween(180))
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            // Rests in between, so an open home screen does not keep the phone busy.
            launch {
                breath.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
                breath.animateTo(0f, tween(900, easing = FastOutSlowInEasing))
            }
            lids.animateTo(0.08f, tween(70))
            lids.animateTo(1f, tween(130))
            delay(Random.nextLong(3200, 5200))
        }
    }
    Box(
        modifier
            .aspectRatio(VIEW_W / VIEW_H)
            .pointerInput(Unit) {
                detectTapGestures {
                    scope.launch { jump() }
                }
            }
            .graphicsLayer {
                transformOrigin = TransformOrigin(0.5f, 1f)
                scaleY = 1f - 0.025f * breath.value + 0.06f * hop.value
                scaleX = 1f + 0.018f * breath.value - 0.05f * hop.value
                translationY = -size.height * 0.14f * hop.value
            },
    ) {
        Image(painterResource(R.drawable.mascot), contentDescription = null, modifier = Modifier.fillMaxSize())
        Canvas(Modifier.fillMaxSize()) {
            val unit = size.width / VIEW_W
            fun at(x: Float, y: Float) = Offset((x - VIEW_X) * unit, (y - VIEW_Y) * unit)
            if (worry > 0.02f) {
                // Covers the painted smile, then bends the mouth the other way.
                drawRect(Brand.Cream, at(47.8f, 52.4f), Size(12.4f, 6.2f) * unit)
                val line = Stroke(1.9f * unit, cap = StrokeCap.Round)
                val mouth = Path().apply {
                    val from = at(49.5f, 54f + 2.6f * worry)
                    val bend = at(54f, 59f - 7f * worry)
                    val to = at(58.5f, 54f + 2.6f * worry)
                    moveTo(from.x, from.y)
                    quadraticTo(bend.x, bend.y, to.x, to.y)
                }
                drawPath(mouth, Brand.Ink, style = line)
                val brow = Brand.Ink.copy(alpha = worry.coerceIn(0f, 1f))
                drawLine(brow, at(41.6f, 43.4f), at(46.4f, 41.4f), 1.5f * unit, StrokeCap.Round)
                drawLine(brow, at(66.4f, 43.4f), at(61.6f, 41.4f), 1.5f * unit, StrokeCap.Round)
            }
            for (x in floatArrayOf(45f, 63f)) {
                val centre = Offset((x - VIEW_X) * unit, (48.5f - VIEW_Y) * unit)
                if (love.value > 0.05f) {
                    drawPath(heart(centre, 4.6f * unit * love.value), Brand.Coral)
                    continue
                }
                val high = 7.4f * lids.value
                drawOval(Brand.Ink, centre - Offset(2.6f, high / 2) * unit, Size(5.2f, high) * unit)
                if (lids.value > 0.6f) drawCircle(Brand.Cream, 0.95f * unit, centre + Offset(1f, -1.6f) * unit)
            }
        }
    }
}

private fun heart(at: Offset, r: Float) = Path().apply {
    moveTo(at.x, at.y + r)
    cubicTo(at.x - r * 1.9f, at.y - r * 0.2f, at.x - r * 0.9f, at.y - r * 1.5f, at.x, at.y - r * 0.45f)
    cubicTo(at.x + r * 0.9f, at.y - r * 1.5f, at.x + r * 1.9f, at.y - r * 0.2f, at.x, at.y + r)
    close()
}

// The part of the 108-unit icon grid that mascot.xml shows.
private const val VIEW_X = 25f
private const val VIEW_Y = 31f
private const val VIEW_W = 58f
private const val VIEW_H = 52f
