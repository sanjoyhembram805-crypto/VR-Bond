package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val BlueHeartLightColorScheme = lightColorScheme(
    primary = RoyalCobalt,
    onPrimary = PureWhite,
    primaryContainer = IceMistContainer,
    onPrimaryContainer = DeepSapphireInk,
    secondary = AzureSecondary,
    onSecondary = PureWhite,
    secondaryContainer = GlacierSecondaryContainer,
    onSecondaryContainer = DeepSapphireInk,
    tertiary = SkyCyanAccent,
    onTertiary = PureWhite,
    tertiaryContainer = SkyCyanContainer,
    onTertiaryContainer = DeepSapphireInk,
    background = CloudBackground,
    onBackground = DeepSapphireInk,
    surface = PorcelainSurface,
    onSurface = DeepSapphireInk,
    surfaceVariant = FrostSurfaceVariant,
    onSurfaceVariant = SlateOnVariant,
    surfaceContainerLowest = PureWhite,
    surfaceContainerLow = ColorTokens.SurfaceLow,
    surfaceContainer = ColorTokens.SurfaceMid,
    surfaceContainerHigh = FrostSurfaceVariant,
    surfaceContainerHighest = GlacierSecondaryContainer,
    outline = MistOutline,
    outlineVariant = MistOutlineVariant,
    error = ErrorRose,
    onError = PureWhite,
    errorContainer = ErrorRoseContainer,
    onErrorContainer = ErrorRose
)

private val BlueHeartDarkColorScheme = darkColorScheme(
    primary = MoonlightPrimary,
    onPrimary = MidnightOnPrimary,
    primaryContainer = DeepOceanContainer,
    onPrimaryContainer = IceInkOnContainer,
    secondary = MoonlightPrimary,
    onSecondary = MidnightOnPrimary,
    secondaryContainer = DeepOceanContainer,
    onSecondaryContainer = IceInkOnContainer,
    tertiary = SkyCyanAccent,
    onTertiary = MidnightOnPrimary,
    tertiaryContainer = DeepOceanContainer,
    onTertiaryContainer = IceInkOnContainer,
    background = MidnightBackground,
    onBackground = MidnightOnSurface,
    surface = MidnightSurface,
    onSurface = MidnightOnSurface,
    surfaceVariant = MidnightSurfaceElevated,
    onSurfaceVariant = MidnightOnSurfaceVariant,
    surfaceContainerLowest = MidnightBackground,
    surfaceContainerLow = MidnightSurface,
    surfaceContainer = MidnightSurfaceElevated,
    surfaceContainerHigh = DeepOceanContainer,
    surfaceContainerHighest = DeepOceanContainer,
    outline = MidnightOutline,
    outlineVariant = MidnightSurfaceElevated,
    error = ErrorRoseContainer,
    onError = ErrorRose,
    errorContainer = ErrorRose,
    onErrorContainer = ErrorRoseContainer
)

private object ColorTokens {
    val SurfaceLow = androidx.compose.ui.graphics.Color(0xFFF9FBFF)
    val SurfaceMid = androidx.compose.ui.graphics.Color(0xFFF1F6FE)
}

val BlueHeartShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun BlueHeartTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) BlueHeartDarkColorScheme else BlueHeartLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = BlueHeartTypography,
        shapes = BlueHeartShapes,
        content = content
    )
}
