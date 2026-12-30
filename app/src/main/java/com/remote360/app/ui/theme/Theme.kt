package com.remote360.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.remote360.app.domain.model.ThemeMode

object Remote360Colors {
    val CharcoalBg = Color(0xFF0E0F12)
    val SurfaceDark = Color(0xFF171920)
    val SurfaceElevated = Color(0xFF21242D)
    val SurfaceStroke = Color(0xFF2C303C)
    val OrangeAccent = Color(0xFFFF6B1A)
    val OrangeGlow = Color(0xFFFF8A47)
    val OrangeContainer = Color(0xFF331A0C)
    val WhiteText = Color(0xFFFFFFFF)
    val SecondaryText = Color(0xFFA6ACB8)
    val TertiaryText = Color(0xFF6E7585)
    val SuccessGreen = Color(0xFF2ECC71)
    val WarningAmber = Color(0xFFF5A623)
    val ErrorRed = Color(0xFFFF5252)

    val LightBg = Color(0xFFF4F5F8)
    val LightSurface = Color(0xFFFFFFFF)
    val LightElevated = Color(0xFFECEEF3)
    val LightText = Color(0xFF111318)
    val LightSecondary = Color(0xFF5A6170)
    val LightOrange = Color(0xFFE8560A)
}

private val DarkColorScheme = darkColorScheme(
    primary = Remote360Colors.OrangeAccent,
    onPrimary = Color.White,
    primaryContainer = Remote360Colors.OrangeContainer,
    onPrimaryContainer = Remote360Colors.OrangeGlow,
    secondary = Remote360Colors.OrangeGlow,
    onSecondary = Color.Black,
    background = Remote360Colors.CharcoalBg,
    onBackground = Remote360Colors.WhiteText,
    surface = Remote360Colors.SurfaceDark,
    onSurface = Remote360Colors.WhiteText,
    surfaceVariant = Remote360Colors.SurfaceElevated,
    onSurfaceVariant = Remote360Colors.SecondaryText,
    outline = Remote360Colors.SurfaceStroke,
    error = Remote360Colors.ErrorRed,
    onError = Color.White
)

private val LightColorScheme = lightColorScheme(
    primary = Remote360Colors.LightOrange,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE4D6),
    onPrimaryContainer = Color(0xFF6E2400),
    secondary = Remote360Colors.OrangeAccent,
    onSecondary = Color.White,
    background = Remote360Colors.LightBg,
    onBackground = Remote360Colors.LightText,
    surface = Remote360Colors.LightSurface,
    onSurface = Remote360Colors.LightText,
    surfaceVariant = Remote360Colors.LightElevated,
    onSurfaceVariant = Remote360Colors.LightSecondary,
    outline = Color(0xFFD5D9E2),
    error = Color(0xFFD32F2F),
    onError = Color.White
)

private val Remote360Typography = Typography(
    displaySmall = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Normal, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, lineHeight = 19.sp),
    bodySmall = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp),
    labelSmall = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.5.sp)
)

private val Remote360Shapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun UniversalRemote360Theme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        typography = Remote360Typography,
        shapes = Remote360Shapes,
        content = content
    )
}
