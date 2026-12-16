package com.tako.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val TakoLight = lightColorScheme(
    primary = Color(0xFF5B4BD8),
    onPrimary = Color.White,
    secondary = Color(0xFF286D68),
    background = Color(0xFFF7F6FB),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFECEAF4),
    onSurface = Color(0xFF1C1B22),
    onSurfaceVariant = Color(0xFF65636F)
)

private val TakoDark = darkColorScheme(
    primary = Color(0xFFB8AEFF),
    onPrimary = Color(0xFF20165D),
    secondary = Color(0xFF8AD3C8),
    background = Color(0xFF111119),
    surface = Color(0xFF1A1A24),
    surfaceVariant = Color(0xFF252531),
    onSurface = Color(0xFFE9E7F0),
    onSurfaceVariant = Color(0xFFB9B6C5)
)

@Composable
fun TakoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) TakoDark else TakoLight,
        content = content
    )
}
