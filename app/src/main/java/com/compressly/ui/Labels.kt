package com.compressly.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.compressly.R
import com.compressly.domain.CompressionPreset
import com.compressly.domain.SpeedPreset
import kotlin.math.roundToInt

@StringRes
fun CompressionPreset.label(): Int = when (this) {
    CompressionPreset.EXTREME -> R.string.preset_extreme
    CompressionPreset.BALANCED -> R.string.preset_balanced
    CompressionPreset.QUALITY -> R.string.preset_quality
    CompressionPreset.CUSTOM -> R.string.preset_custom
}

@StringRes
fun CompressionPreset.blurb(): Int = when (this) {
    CompressionPreset.EXTREME -> R.string.blurb_extreme
    CompressionPreset.BALANCED -> R.string.blurb_balanced
    CompressionPreset.QUALITY -> R.string.blurb_quality
    CompressionPreset.CUSTOM -> R.string.blurb_custom
}

@StringRes
fun SpeedPreset.labelRes(): Int = when (this) {
    SpeedPreset.CHIP -> R.string.speed_chip
    SpeedPreset.ULTRAFAST -> R.string.speed_ultrafast
    SpeedPreset.SUPERFAST -> R.string.speed_superfast
    SpeedPreset.VERYFAST -> R.string.speed_veryfast
    SpeedPreset.FASTER -> R.string.speed_faster
    SpeedPreset.MEDIUM -> R.string.speed_medium
    SpeedPreset.SLOW -> R.string.speed_slow
    SpeedPreset.SLOWER -> R.string.speed_slower
    SpeedPreset.VERYSLOW -> R.string.speed_veryslow
}

@StringRes
fun qualityHint(crf: Int): Int = when {
    crf <= 20 -> R.string.quality_lossless
    crf <= 24 -> R.string.quality_high
    crf <= 28 -> R.string.quality_good
    crf <= 32 -> R.string.quality_noticeable
    else -> R.string.quality_small
}

@Composable
fun savedText(fraction: Float): String =
    stringResource(R.string.percent_smaller, (fraction * 100).roundToInt())

fun etaText(context: Context, seconds: Long?): String? {
    if (seconds == null || seconds < 0) return null
    val time = when {
        seconds < 60 -> "${seconds}s"
        seconds < 3600 -> "${seconds / 60}m ${seconds % 60}s"
        else -> "${seconds / 3600}h ${seconds / 60 % 60}m"
    }
    return context.getString(R.string.time_left, time)
}
