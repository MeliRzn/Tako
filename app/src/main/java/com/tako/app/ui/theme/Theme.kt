package com.tako.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val TakoDark = darkColorScheme(
    primary = Color(0xFF35C779),
    onPrimary = Color(0xFF082013),
    secondary = Color(0xFF63D999),
    background = Color(0xFF080D0B),
    surface = Color(0xFF101815),
    surfaceVariant = Color(0xFF17231C),
    onSurface = Color(0xFFE7F1EA),
    onSurfaceVariant = Color(0xFF9BB3A4)
)

@Composable
fun TakoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TakoDark,
        content = content
    )
}
