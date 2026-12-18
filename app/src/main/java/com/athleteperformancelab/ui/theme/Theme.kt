package com.athleteperformancelab.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val DarkColorScheme = darkColorScheme(
    primary = LabDarkPrimary,
    secondary = LabDarkSecondary,
    tertiary = LabDarkTertiary,
    background = LabDarkBackground,
    surface = LabDarkSurface,
    surfaceVariant = LabDarkSurfaceVariant,
    onPrimary = LabDarkBackground,
    onSecondary = LabDarkBackground,
    onTertiary = LabDarkBackground,
    onBackground = LabDarkOnBackground,
    onSurface = LabDarkOnSurface,
    error = LabDarkError,
    outline = LabDarkOutline
)

private val LightColorScheme = lightColorScheme(
    primary = LabLightPrimary,
    secondary = LabLightSecondary,
    tertiary = LabLightTertiary,
    background = LabLightBackground,
    surface = LabLightSurface,
    surfaceVariant = LabLightSurfaceVariant,
    onPrimary = LabLightBackground,
    onSecondary = LabLightBackground,
    onTertiary = LabLightBackground,
    onBackground = LabLightOnBackground,
    onSurface = LabLightOnSurface,
    error = LabLightError,
    outline = LabLightOutline
)

@Composable
fun AthleteLabTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = LabTypography,
        content = content
    )
}
