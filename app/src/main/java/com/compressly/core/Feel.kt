package com.compressly.core

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition
import android.os.Vibrator
import android.os.VibratorManager

/** One stroke of a pattern: which movement of the motor, how strong, and the pause before it. */
class Stroke(val kind: Kind, val strength: Float, val pauseMs: Int = 0) {
    enum class Kind { TICK, SOFT_TICK, CLICK, RISE, FALL }
}

/**
 * How things feel. Small everyday touches stay faint, and only moments that matter get a
 * rhythm. Longer ones are timed to what moves on screen at the same moment.
 */
enum class Feel(vararg val strokes: Stroke) {
    /** Any button. */
    TAP(Stroke(Stroke.Kind.TICK, 0.45f)),

    /** A cut slides under the playhead, like the teeth of a dial. */
    NOTCH(Stroke(Stroke.Kind.SOFT_TICK, 0.6f)),

    /** A clip or its edge is picked up. */
    LIFT(Stroke(Stroke.Kind.SOFT_TICK, 0.4f), Stroke(Stroke.Kind.TICK, 0.7f, 25)),

    /** It is put down again. */
    DROP(Stroke(Stroke.Kind.CLICK, 0.45f)),

    /** An edge cannot be pulled any further. */
    EDGE(Stroke(Stroke.Kind.CLICK, 0.8f)),

    /** Scissors: the blades meet, then snap shut. */
    CUT(Stroke(Stroke.Kind.TICK, 0.6f), Stroke(Stroke.Kind.CLICK, 1f, 45)),

    /** Something new pops in with a small bounce. */
    ADD(Stroke(Stroke.Kind.CLICK, 0.6f), Stroke(Stroke.Kind.SOFT_TICK, 0.5f, 70)),

    /** Something falls away. */
    REMOVE(Stroke(Stroke.Kind.FALL, 0.6f), Stroke(Stroke.Kind.SOFT_TICK, 0.6f)),

    /** Saving starts: a short run-up. */
    START(Stroke(Stroke.Kind.RISE, 0.5f), Stroke(Stroke.Kind.CLICK, 0.8f)),

    /** The mascot's two jumps: up, land, higher, land, and a little sparkle. */
    SAVED(
        Stroke(Stroke.Kind.RISE, 0.4f),
        Stroke(Stroke.Kind.CLICK, 0.75f, 125),
        Stroke(Stroke.Kind.RISE, 0.6f, 550),
        Stroke(Stroke.Kind.CLICK, 1f, 125),
        Stroke(Stroke.Kind.TICK, 0.55f, 70),
        Stroke(Stroke.Kind.TICK, 0.4f, 60),
        Stroke(Stroke.Kind.TICK, 0.25f, 60),
    ),

    /** A head shake that dies down together with the message on screen. */
    PROBLEM(
        Stroke(Stroke.Kind.CLICK, 1f),
        Stroke(Stroke.Kind.CLICK, 0.7f, 85),
        Stroke(Stroke.Kind.CLICK, 0.45f, 85),
        Stroke(Stroke.Kind.TICK, 0.35f, 85),
    );

    /** Plays it, unless the phone has no motor. The system's touch-vibration setting applies. */
    fun play(context: Context) {
        val now = SystemClock.uptimeMillis()
        // A button's own tap must not cut off the richer feel its action has just started.
        val small = this == TAP || this == NOTCH
        if (small && now < quietUntil) return
        if (this == NOTCH) {
            // A quick fling passes many cuts; a buzz saw would be worse than nothing.
            if (now - lastNotch < NOTCH_GAP_MS) return
            lastNotch = now
        }
        val motor = motor(context) ?: return
        if (!small) quietUntil = now + strokes.sumOf { it.pauseMs + length(it.kind) } + 40
        val effect = composed(motor) ?: plain(motor)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            motor.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        } else {
            @Suppress("DEPRECATION")
            motor.vibrate(effect, android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build())
        }
    }

    @android.annotation.SuppressLint("WrongConstant") // Lint loses track of the constants inside the array.
    /** Crisp strokes made for the phone's own motor; null when it does not know them. */
    private fun composed(motor: Vibrator): VibrationEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val low = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        fun primitive(kind: Stroke.Kind) = when (kind) {
            Stroke.Kind.TICK -> Composition.PRIMITIVE_TICK
            Stroke.Kind.SOFT_TICK -> if (low) Composition.PRIMITIVE_LOW_TICK else Composition.PRIMITIVE_TICK
            Stroke.Kind.CLICK -> Composition.PRIMITIVE_CLICK
            Stroke.Kind.RISE -> Composition.PRIMITIVE_QUICK_RISE
            Stroke.Kind.FALL -> Composition.PRIMITIVE_QUICK_FALL
        }
        if (!motor.areAllPrimitivesSupported(*strokes.map { primitive(it.kind) }.distinct().toIntArray())) return null
        return VibrationEffect.startComposition()
            .also { c -> strokes.forEach { c.addPrimitive(primitive(it.kind), it.strength, it.pauseMs) } }
            .compose()
    }

    /** The same rhythm as plain pulses, for simpler motors. */
    private fun plain(motor: Vibrator): VibrationEffect {
        val times = mutableListOf<Long>()
        val levels = mutableListOf<Int>()
        for (stroke in strokes) {
            val on = pulse(stroke.kind)
            times += (stroke.pauseMs + length(stroke.kind) - on).toLong()
            levels += 0
            times += on.toLong()
            levels += (stroke.strength * 255).toInt().coerceIn(1, 255)
        }
        return if (motor.hasAmplitudeControl()) {
            VibrationEffect.createWaveform(times.toLongArray(), levels.toIntArray(), -1)
        } else {
            VibrationEffect.createWaveform(times.toLongArray(), -1)
        }
    }

    companion object {
        private const val NOTCH_GAP_MS = 45L
        private var quietUntil = 0L
        private var lastNotch = 0L

        private fun length(kind: Stroke.Kind) = when (kind) {
            Stroke.Kind.RISE -> 150
            Stroke.Kind.FALL -> 100
            else -> 20
        }

        private fun pulse(kind: Stroke.Kind) = when (kind) {
            Stroke.Kind.TICK, Stroke.Kind.SOFT_TICK -> 8
            Stroke.Kind.CLICK -> 18
            Stroke.Kind.RISE, Stroke.Kind.FALL -> 30
        }

        private fun motor(context: Context): Vibrator? {
            val found = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            return found?.takeIf { it.hasVibrator() }
        }
    }
}
