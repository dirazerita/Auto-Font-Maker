package com.jodmdia.autofontmaker.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Palet "kertas & tinta": latar krem hangat, tinta gelap, aksen terakota dan hijau toska tua. */
object Palette {
    val Paper = Color(0xFFF3EFE6)
    val PaperDeep = Color(0xFFE9E2D4)
    val Card = Color(0xFFFFFDF8)
    val Ink = Color(0xFF1D1B19)
    val InkSoft = Color(0xFF5B544C)
    val InkFaint = Color(0xFF8E857A)
    val Line = Color(0xFFD9CFBE)
    val Terracotta = Color(0xFFD2552B)
    val TerracottaSoft = Color(0xFFF6DED3)
    val Teal = Color(0xFF2E6F62)
    val TealSoft = Color(0xFFD7E8E2)
    val Warn = Color(0xFFB7791F)
    val Danger = Color(0xFFB3261E)
    val Rail = Color(0xFF24211E)
}

private val scheme = lightColorScheme(
    primary = Palette.Terracotta,
    onPrimary = Color.White,
    primaryContainer = Palette.TerracottaSoft,
    onPrimaryContainer = Palette.Ink,
    secondary = Palette.Teal,
    onSecondary = Color.White,
    secondaryContainer = Palette.TealSoft,
    onSecondaryContainer = Palette.Ink,
    background = Palette.Paper,
    onBackground = Palette.Ink,
    surface = Palette.Card,
    onSurface = Palette.Ink,
    surfaceVariant = Palette.PaperDeep,
    onSurfaceVariant = Palette.InkSoft,
    outline = Palette.Line,
    outlineVariant = Palette.Line,
    error = Palette.Danger,
)

private val type = Typography(
    titleLarge = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
    bodyMedium = TextStyle(fontSize = 13.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelLarge = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = type, content = content)
}
