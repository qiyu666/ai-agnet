package com.example.agnet.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = Color(0xFF4DD8C7),
    onPrimary = Color(0xFF003731),
    primaryContainer = Color(0xFF0E4A44),
    onPrimaryContainer = Color(0xFF9DF2E6),
    secondary = Color(0xFFB0CCC6),
    background = Color(0xFF0A0F0E),
    onBackground = Color(0xFFE0E6E3),
    surface = Color(0xFF101715),
    onSurface = Color(0xFFE0E6E3),
    surfaceVariant = Color(0xFF1B2623),
    onSurfaceVariant = Color(0xFFB9C5C0),
    outline = Color(0xFF3C4A46),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3A0B07)
)

@Composable
fun AgnetTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkColors, content = content)
}
