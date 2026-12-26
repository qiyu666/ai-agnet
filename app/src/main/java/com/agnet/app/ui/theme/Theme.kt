package com.agnet.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

data class Accent(
    val id: String,
    val name: String,
    val start: Color,
    val end: Color
)

object Accents {
    val violet = Accent("violet", "星紫", Color(0xFF8B7CFF), Color(0xFF5B46E8))
    val blue = Accent("blue", "海蓝", Color(0xFF6FB1FF), Color(0xFF2F55CC))
    val cyan = Accent("cyan", "青瓷", Color(0xFF5AD3CB), Color(0xFF1C8F8A))
    val green = Accent("green", "森绿", Color(0xFF5BD88C), Color(0xFF148A52))
    val orange = Accent("orange", "暖橙", Color(0xFFFF9F60), Color(0xFFD9541E))
    val pink = Accent("pink", "樱粉", Color(0xFFFF86BA), Color(0xFFC93B7E))
    val all = listOf(violet, blue, cyan, green, orange, pink)
    fun byId(id: String): Accent = all.firstOrNull { it.id == id } ?: violet
}

data class Palette(
    val dark: Boolean,
    val bg: Color,
    val surface: Color,
    val card: Color,
    val border: Color,
    val text: Color,
    val sub: Color,
    val codeBg: Color,
    val accent: Accent,
    val bubble: List<Color>,
    val danger: Color,
    val good: Color,
    val warn: Color
) {
    companion object {
        fun of(dark: Boolean, accent: Accent): Palette = if (dark) Palette(
            dark = true,
            bg = Color(0xFF0B0D12),
            surface = Color(0xFF12151D),
            card = Color(0xFF171B26),
            border = Color(0xFF262C3D),
            text = Color(0xFFEAECF5),
            sub = Color(0xFF8E96AD),
            codeBg = Color(0xFF0D1017),
            accent = accent,
            bubble = listOf(accent.start, accent.end),
            danger = Color(0xFFFF6B6B),
            good = Color(0xFF5BD88C),
            warn = Color(0xFFFFC46B)
        ) else Palette(
            dark = false,
            bg = Color(0xFFF5F6FA),
            surface = Color(0xFFFFFFFF),
            card = Color(0xFFFFFFFF),
            border = Color(0xFFE3E7F0),
            text = Color(0xFF171A24),
            sub = Color(0xFF6B7387),
            codeBg = Color(0xFFF3F5FA),
            accent = accent,
            bubble = listOf(accent.start, accent.end),
            danger = Color(0xFFE5484D),
            good = Color(0xFF16A34A),
            warn = Color(0xFFD97706)
        )
    }
}

val LocalPalette = staticCompositionLocalOf<Palette> { Palette.of(true, Accents.violet) }

private val AppTypography = Typography(
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontSize = 11.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun AgenticTheme(
    themeMode: String,
    accentId: String,
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val accent = Accents.byId(accentId)
    val palette = Palette.of(dark, accent)

    val scheme = if (dark) darkColorScheme(
        primary = accent.start,
        onPrimary = Color.White,
        primaryContainer = accent.end.copy(alpha = 0.30f),
        onPrimaryContainer = Color.White,
        secondary = accent.start,
        onSecondary = Color.White,
        background = palette.bg,
        onBackground = palette.text,
        surface = palette.surface,
        onSurface = palette.text,
        surfaceVariant = palette.card,
        onSurfaceVariant = palette.sub,
        outline = palette.border,
        error = palette.danger,
        onError = Color.White
    ) else lightColorScheme(
        primary = accent.end,
        onPrimary = Color.White,
        primaryContainer = accent.start.copy(alpha = 0.18f),
        onPrimaryContainer = palette.text,
        secondary = accent.end,
        onSecondary = Color.White,
        background = palette.bg,
        onBackground = palette.text,
        surface = palette.surface,
        onSurface = palette.text,
        surfaceVariant = palette.card,
        onSurfaceVariant = palette.sub,
        outline = palette.border,
        error = palette.danger,
        onError = Color.White
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(
            colorScheme = scheme,
            typography = AppTypography,
            content = content
        )
    }
}
