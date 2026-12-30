package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val ExplorerDarkColorScheme = darkColorScheme(
    primary = ExplorerCyan,
    onPrimary = ExplorerNavyDeep,
    primaryContainer = ExplorerNavy,
    onPrimaryContainer = HudTextPrimary,
    secondary = ExplorerGold,
    onSecondary = ExplorerNavyDeep,
    tertiary = ExplorerAmber,
    background = ExplorerNavyDeep,
    onBackground = HudTextPrimary,
    surface = ExplorerNavy,
    onSurface = HudTextPrimary,
    surfaceVariant = ExplorerNavyGlass,
    onSurfaceVariant = HudTextSecondary,
    outline = ExplorerNavyStroke
)

@Composable
fun ExplorerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ExplorerDarkColorScheme,
        typography = ExplorerTypography,
        content = content
    )
}
