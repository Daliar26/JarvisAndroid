package com.example.jarvis.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val JarvisColors = darkColorScheme(
    primary = Color(0xFF35D6C5),
    onPrimary = Color(0xFF04211D),
    secondary = Color(0xFF3DA5FF),
    onSecondary = Color(0xFF021A33),
    background = Color(0xFF07131F),
    onBackground = Color(0xFFE6F1FF),
    surface = Color(0xFF0E2233),
    onSurface = Color(0xFFE6F1FF),
    surfaceVariant = Color(0xFF13304A),
    onSurfaceVariant = Color(0xFF9FB8CC),
    error = Color(0xFFFF6B6B),
)

@Composable
fun JarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = JarvisColors, content = content)
}
