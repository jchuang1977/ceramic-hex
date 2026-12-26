package com.jchuang1977.ceramichex.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

internal val Paper = Color(0xFFF7F2E8)
internal val Kiln = Color(0xFFEDE3D2)
internal val Bisque = Color(0xFFCDBCA1)
internal val Ink = Color(0xFF302A23)
internal val MutedInk = Color(0xFF675849)
internal val Teal = Color(0xFF315E54)
internal val Terracotta = Color(0xFFA7482D)
internal val Highlight = Color(0xFFFFE7A2)

private val palette = lightColorScheme(
    primary = Teal,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8E9DE),
    onPrimaryContainer = Color(0xFF173E33),
    secondary = Terracotta,
    onSecondary = Color.White,
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = Kiln,
    onSurfaceVariant = MutedInk,
    outline = Color(0xFF877660),
    error = Terracotta,
)

private val type = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 40.sp,
        lineHeight = 48.sp,
    ),
    headlineSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 25.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
)

@Composable
internal fun CeramicTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = palette, typography = type, content = content)
}
