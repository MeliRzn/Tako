package com.tako.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val TakoDark = darkColorScheme(
    primary = Color(0xFFB8AEFF),
    onPrimary = Color(0xFF20165D),
    secondary = Color(0xFF8AD3C8),
    background = Color(0xFF08080B),
    surface = Color(0xFF111116),
    surfaceVariant = Color(0xFF19191F),
    onSurface = Color(0xFFE9E7F0),
    onSurfaceVariant = Color(0xFFB9B6C5)
)

@Composable
fun TakoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TakoDark,
        content = content
    )
}
