@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.myiptv.tv.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

/** Palette sombre, contrastée, lisible à 3 mètres. */
object AppColors {
    val Background = Color(0xFF0E1015)
    val Surface = Color(0xFF1A1D24)
    val SurfaceHigh = Color(0xFF2A303B)
    val Overlay = Color(0xE6101218)
    val Primary = Color(0xFF4F8CFF)
    val OnSurface = Color(0xFFE8EAF0)
    val OnSurfaceDim = Color(0xFFA0A6B3)
    val Focus = Color.White
    val Error = Color(0xFFFF6B6B)
    val Success = Color(0xFF4CD58A)
    val Favorite = Color(0xFFFFC94D)
}

/** Typographies agrandies pour la TV. */
object AppText {
    val Display = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Bold, color = AppColors.OnSurface)
    val Title = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, color = AppColors.OnSurface)
    val Section = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = AppColors.OnSurface)
    val Body = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.Normal, color = AppColors.OnSurface)
    val BodyStrong = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = AppColors.OnSurface)
    val Caption = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Normal, color = AppColors.OnSurfaceDim)
}

/** Marges de sécurité « overscan » recommandées pour les téléviseurs. */
object AppDimens {
    val ScreenHorizontal = 48.dp
    val ScreenVertical = 28.dp
}

private val ColorScheme = darkColorScheme(
    primary = AppColors.Primary,
    onPrimary = Color.White,
    background = AppColors.Background,
    onBackground = AppColors.OnSurface,
    surface = AppColors.Surface,
    onSurface = AppColors.OnSurface,
    surfaceVariant = AppColors.SurfaceHigh,
    onSurfaceVariant = AppColors.OnSurfaceDim,
    error = AppColors.Error,
)

@Composable
fun MyIptvTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = ColorScheme, content = content)
}
