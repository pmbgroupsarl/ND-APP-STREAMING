package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ColorAlphaOutline = NdOutline.copy(alpha = 0.55f)

private val NdDarkColorScheme = darkColorScheme(
    primary = NdOrange,
    onPrimary = NdWhite,
    primaryContainer = NdOrangeMuted,
    onPrimaryContainer = NdOrange,
    secondary = NdOrangeDeep,
    onSecondary = NdWhite,
    secondaryContainer = NdSurfaceElevated,
    onSecondaryContainer = NdWhite,
    tertiary = NdLiveGreen,
    onTertiary = NdObsidian,
    background = NdObsidian,
    onBackground = NdWhite,
    surface = NdObsidian,
    onSurface = NdWhite,
    surfaceVariant = NdCharcoal,
    onSurfaceVariant = NdTextSecondary,
    surfaceContainerLowest = NdObsidian,
    surfaceContainerLow = NdCharcoal,
    surfaceContainer = NdCharcoal,
    surfaceContainerHigh = NdSurfaceElevated,
    surfaceContainerHighest = NdSurfaceHighest,
    outline = NdOutline,
    outlineVariant = ColorAlphaOutline,
    error = NdErrorRed,
    onError = NdWhite
)

val NdShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun NdStreamTheme(
    content: @Composable () -> Unit
) {
    // Native cinema dark mode is the core identity of ND Stream (NEW DYNAMIC CONSTRUCT).
    MaterialTheme(
        colorScheme = NdDarkColorScheme,
        typography = NdTypography,
        shapes = NdShapes,
        content = content
    )
}
