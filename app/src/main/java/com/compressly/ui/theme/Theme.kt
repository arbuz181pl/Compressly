package com.compressly.ui.theme

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.compressly.R

/** The Compressly palette, shared with the website in docs/. */
object Brand {
    val Yellow = Color(0xFFFFD02E)
    val Ink = Color(0xFF2A1640)
    val Coral = Color(0xFFFF6B57)
    val Sky = Color(0xFF8ED8FF)
    val Cream = Color(0xFFFFFDF6)
    val Lilac = Color(0xFFE9E1F0)
}

// One bright scheme for every phone: the look is the brand, so it ignores wallpaper colours
// and dark mode.
private val Scheme = lightColorScheme(
    primary = Brand.Ink,
    onPrimary = Brand.Cream,
    primaryContainer = Brand.Coral,
    onPrimaryContainer = Brand.Ink,
    secondary = Brand.Ink,
    onSecondary = Brand.Cream,
    secondaryContainer = Brand.Sky,
    onSecondaryContainer = Brand.Ink,
    tertiary = Brand.Coral,
    onTertiary = Brand.Ink,
    tertiaryContainer = Brand.Yellow,
    onTertiaryContainer = Brand.Ink,
    background = Brand.Yellow,
    onBackground = Brand.Ink,
    surface = Brand.Yellow,
    onSurface = Brand.Ink,
    surfaceVariant = Brand.Lilac,
    onSurfaceVariant = Color(0xFF55416B),
    surfaceTint = Brand.Cream,
    surfaceBright = Brand.Cream,
    surfaceDim = Brand.Lilac,
    surfaceContainerLowest = Brand.Cream,
    surfaceContainerLow = Brand.Cream,
    surfaceContainer = Brand.Cream,
    surfaceContainerHigh = Brand.Cream,
    surfaceContainerHighest = Brand.Cream,
    outline = Color(0xFF6E5A85),
    outlineVariant = Color(0xFFD6C9E2),
    error = Color(0xFFA81530),
    onError = Brand.Cream,
    errorContainer = Color(0xFFFFC9C2),
    onErrorContainer = Color(0xFF5C0A1A),
)

@OptIn(ExperimentalTextApi::class)
private fun fredoka(weight: Int) = Font(
    R.font.fredoka,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

private val Fredoka = FontFamily(fredoka(400), fredoka(500), fredoka(600), fredoka(700))

private val Type = Typography().run {
    fun TextStyle.brand(weight: FontWeight) = copy(fontFamily = Fredoka, fontWeight = weight)
    Typography(
        displayLarge = displayLarge.brand(FontWeight.Bold),
        displayMedium = displayMedium.brand(FontWeight.Bold),
        displaySmall = displaySmall.brand(FontWeight.Bold),
        headlineLarge = headlineLarge.brand(FontWeight.Bold),
        headlineMedium = headlineMedium.brand(FontWeight.Bold),
        headlineSmall = headlineSmall.brand(FontWeight.Bold),
        titleLarge = titleLarge.brand(FontWeight.SemiBold),
        titleMedium = titleMedium.brand(FontWeight.SemiBold),
        titleSmall = titleSmall.brand(FontWeight.SemiBold),
        bodyLarge = bodyLarge.brand(FontWeight.Medium),
        bodyMedium = bodyMedium.brand(FontWeight.Medium),
        bodySmall = bodySmall.brand(FontWeight.Medium),
        labelLarge = labelLarge.brand(FontWeight.SemiBold),
        labelMedium = labelMedium.brand(FontWeight.SemiBold),
        labelSmall = labelSmall.brand(FontWeight.SemiBold),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CompresslyTheme(content: @Composable () -> Unit) {
    MaterialExpressiveTheme(
        colorScheme = Scheme,
        motionScheme = MotionScheme.expressive(),
        shapes = Shapes(),
        typography = Type,
    ) {
        // Text outside any surface would otherwise fall back to plain black.
        CompositionLocalProvider(LocalContentColor provides Brand.Ink, content = content)
    }
}
