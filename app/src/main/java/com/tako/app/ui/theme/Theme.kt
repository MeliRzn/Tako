package com.tako.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * One visual language for the whole app. The palette is intentionally dark, but the
 * accents stay soft so messages and navigation do not compete with the content.
 */
object TakoColors {
    val Background = Color(0xFF121118)
    val BackgroundDeep = Color(0xFF0D0C12)
    val Surface = Color(0xFF1C1A24)
    val SurfaceRaised = Color(0xFF27232F)
    val SurfaceSoft = Color(0xFF211E2A)
    val Outline = Color(0xFF3A3445)
    val OutlineSoft = Color(0xFF2D2837)

    val Lavender = Color(0xFFC9B8F2)
    val LavenderStrong = Color(0xFFAE97E5)
    val LavenderContainer = Color(0xFF383047)
    val OnLavender = Color(0xFF251D35)
    val Mint = Color(0xFFA9DFC9)
    val MintContainer = Color(0xFF263D36)
    val OnMint = Color(0xFF17352B)
    val Peach = Color(0xFFF2C7B8)
    val PeachContainer = Color(0xFF45332F)
    val Pink = Color(0xFFE7B9D4)
    val PinkContainer = Color(0xFF40303D)
    val Blue = Color(0xFFB4CDEF)
    val BlueContainer = Color(0xFF293848)

    val TextPrimary = Color(0xFFF5F1F8)
    val TextSecondary = Color(0xFFB9B1C4)
    val TextMuted = Color(0xFF8E879B)
    val Error = Color(0xFFF0A6B2)
    val ErrorContainer = Color(0xFF442A35)
    val OnError = Color(0xFF351923)
    val Success = Color(0xFFA9DFC9)
}

private val TakoDark = darkColorScheme(
    primary = TakoColors.Lavender,
    onPrimary = TakoColors.OnLavender,
    primaryContainer = TakoColors.LavenderContainer,
    onPrimaryContainer = TakoColors.Lavender,
    secondary = TakoColors.Mint,
    onSecondary = TakoColors.OnMint,
    secondaryContainer = TakoColors.MintContainer,
    onSecondaryContainer = TakoColors.Mint,
    tertiary = TakoColors.Peach,
    onTertiary = TakoColors.OnLavender,
    tertiaryContainer = TakoColors.PeachContainer,
    onTertiaryContainer = TakoColors.Peach,
    background = TakoColors.Background,
    onBackground = TakoColors.TextPrimary,
    surface = TakoColors.Surface,
    onSurface = TakoColors.TextPrimary,
    surfaceVariant = TakoColors.SurfaceRaised,
    onSurfaceVariant = TakoColors.TextSecondary,
    surfaceTint = TakoColors.Lavender,
    inverseSurface = TakoColors.TextPrimary,
    inverseOnSurface = TakoColors.Background,
    inversePrimary = TakoColors.LavenderStrong,
    outline = TakoColors.Outline,
    outlineVariant = TakoColors.OutlineSoft,
    error = TakoColors.Error,
    onError = TakoColors.OnError,
    errorContainer = TakoColors.ErrorContainer,
    onErrorContainer = TakoColors.Error
)

private val TakoTypography = Typography(
    displaySmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 42.sp,
        lineHeight = 48.sp,
        letterSpacing = (-0.8).sp
    ),
    headlineLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 32.sp,
        lineHeight = 38.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 27.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.35).sp
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 23.sp,
        lineHeight = 29.sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 23.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.1.sp
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.35.sp
    )
)

private val TakoShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(30.dp)
)

@Composable
fun TakoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TakoDark,
        typography = TakoTypography,
        shapes = TakoShapes,
        content = content
    )
}
