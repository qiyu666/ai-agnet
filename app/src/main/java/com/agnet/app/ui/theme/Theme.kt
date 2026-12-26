package com.agnet.app.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/** 间距 token（对齐 aicode 的 Spacing 习惯：扁平、紧凑、留白克制）。 */
object Spacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
}

/**
 * 主题种子：描述一套主题长什么样的 10 个关键色，
 * 其余 Material 槽位与语义色由 [paletteOf] 推导（参考 aicode 的 seed→scheme 推导方式，
 * 数值取自 aicode 的 4 套预设）。
 */
data class ThemeSeed(
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val outlineVariant: Color
)

data class ThemePreset(
    val id: String,
    val name: String,
    val light: ThemeSeed,
    val dark: ThemeSeed
) {
    fun preview(dark: Boolean): Pair<Color, Color> =
        (if (dark) this.dark else this.light).let { it.primary to it.background }
}

/** 4 套预设，配色数值来自 jieapi/aicode（MIT 协议项目）的 AppThemePreset。 */
object ThemePresets {
    val DEFAULT = ThemePreset(
        id = "default",
        name = "品牌蓝",
        light = ThemeSeed(
            primary = Color(0xFF3B82F6),
            secondary = Color(0xFF0284C7),
            tertiary = Color(0xFF16A34A),
            background = Color(0xFFF4F5F7),
            surface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFEAF4FF),
            onSurface = Color(0xFF0F172A),
            onSurfaceVariant = Color(0xFF475569),
            outline = Color(0xFFD1D1D6),
            outlineVariant = Color(0xFFE5E5EA)
        ),
        dark = ThemeSeed(
            primary = Color(0xFF60A5FA),
            secondary = Color(0xFF7DD3FC),
            tertiary = Color(0xFF22C55E),
            background = Color(0xFF07111F),
            surface = Color(0xFF0D1B2E),
            surfaceVariant = Color(0xFF13273F),
            onSurface = Color(0xFFEAF2FF),
            onSurfaceVariant = Color(0xFFB8C7DA),
            outline = Color(0xFF64748B),
            outlineVariant = Color(0xFF334155)
        )
    )

    val COFFEE = ThemePreset(
        id = "coffee",
        name = "咖啡",
        light = ThemeSeed(
            primary = Color(0xFFC15F3C),
            secondary = Color(0xFF6A9BCC),
            tertiary = Color(0xFF788C5D),
            background = Color(0xFFF5F3EC),
            surface = Color(0xFFFCFBF7),
            surfaceVariant = Color(0xFFEDEAE0),
            onSurface = Color(0xFF141413),
            onSurfaceVariant = Color(0xFF6B6761),
            outline = Color(0xFFB0AEA5),
            outlineVariant = Color(0xFFE4E0D4)
        ),
        dark = ThemeSeed(
            primary = Color(0xFFE08A6B),
            secondary = Color(0xFF8FB4DB),
            tertiary = Color(0xFF9AAF7C),
            background = Color(0xFF1A1917),
            surface = Color(0xFF232220),
            surfaceVariant = Color(0xFF2E2C29),
            onSurface = Color(0xFFFAF9F5),
            onSurfaceVariant = Color(0xFFB0AEA5),
            outline = Color(0xFF6B6862),
            outlineVariant = Color(0xFF373734)
        )
    )

    val GRAPHITE = ThemePreset(
        id = "graphite",
        name = "石墨",
        light = ThemeSeed(
            primary = Color(0xFF3F4650),
            secondary = Color(0xFF6B7280),
            tertiary = Color(0xFF0E7490),
            background = Color(0xFFF2F3F5),
            surface = Color(0xFFFBFBFC),
            surfaceVariant = Color(0xFFE9EAED),
            onSurface = Color(0xFF17191C),
            onSurfaceVariant = Color(0xFF5C6169),
            outline = Color(0xFFA6ABB3),
            outlineVariant = Color(0xFFDFE1E5)
        ),
        dark = ThemeSeed(
            primary = Color(0xFFB9C0CC),
            secondary = Color(0xFF8B93A0),
            tertiary = Color(0xFF22D3EE),
            background = Color(0xFF101114),
            surface = Color(0xFF191B1F),
            surfaceVariant = Color(0xFF23262B),
            onSurface = Color(0xFFECEDEF),
            onSurfaceVariant = Color(0xFF9BA1AA),
            outline = Color(0xFF5E646D),
            outlineVariant = Color(0xFF2F333A)
        )
    )

    val FOREST = ThemePreset(
        id = "forest",
        name = "森林",
        light = ThemeSeed(
            primary = Color(0xFF15803D),
            secondary = Color(0xFF0F766E),
            tertiary = Color(0xFFB45309),
            background = Color(0xFFF1F7F2),
            surface = Color(0xFFFBFDFB),
            surfaceVariant = Color(0xFFE3EFE5),
            onSurface = Color(0xFF12211A),
            onSurfaceVariant = Color(0xFF4F6357),
            outline = Color(0xFF9CB4A3),
            outlineVariant = Color(0xFFD8E7DB)
        ),
        dark = ThemeSeed(
            primary = Color(0xFF4ADE80),
            secondary = Color(0xFF2DD4BF),
            tertiary = Color(0xFFFBBF24),
            background = Color(0xFF0A1410),
            surface = Color(0xFF12201A),
            surfaceVariant = Color(0xFF1B2E24),
            onSurface = Color(0xFFE6F2E9),
            onSurfaceVariant = Color(0xFF9CB8A6),
            outline = Color(0xFF567A63),
            outlineVariant = Color(0xFF263B2F)
        )
    )

    /** Material You 动态取色（Android 12+）；低版本会自动回退到品牌蓝。 */
    val DYNAMIC = ThemePreset(
        id = "dynamic",
        name = "动态取色",
        light = ThemeSeed(
            primary = Color(0xFF6750A4),
            secondary = Color(0xFF625B71),
            tertiary = Color(0xFF7D5260),
            background = Color(0xFFFEF7FF),
            surface = Color(0xFFFEF7FF),
            surfaceVariant = Color(0xFFE7E0EC),
            onSurface = Color(0xFF1D1B20),
            onSurfaceVariant = Color(0xFF49454F),
            outline = Color(0xFF79747E),
            outlineVariant = Color(0xFFCAC4D0)
        ),
        dark = ThemeSeed(
            primary = Color(0xFFD0BCFF),
            secondary = Color(0xFFCCC2DC),
            tertiary = Color(0xFFEFB8C8),
            background = Color(0xFF141218),
            surface = Color(0xFF141218),
            surfaceVariant = Color(0xFF49454F),
            onSurface = Color(0xFFE6E0E9),
            onSurfaceVariant = Color(0xFFCAC4D0),
            outline = Color(0xFF938F99),
            outlineVariant = Color(0xFF49454F)
        )
    )

    val ALL = listOf(DEFAULT, COFFEE, GRAPHITE, FOREST, DYNAMIC)
    fun byId(id: String): ThemePreset = ALL.firstOrNull { it.id == id } ?: DEFAULT
}

/** 功能色：跨主题固定色相，只随明暗切换（aicode 的 FunctionalHues）。 */
private val functionalHues = mapOf(
    true to mapOf(
        "danger" to Color(0xFFF87171),
        "good" to Color(0xFF4ADE80),
        "warn" to Color(0xFFFBBF24),
        "info" to Color(0xFF38BDF8)
    ),
    false to mapOf(
        "danger" to Color(0xFFDC2626),
        "good" to Color(0xFF22C55E),
        "warn" to Color(0xFFF59E0B),
        "info" to Color(0xFF0284C7)
    )
)

/** 终端配色预设（数值取自 aicode 的 TerminalThemePreset）。 */
data class TerminalTheme(
    val id: String,
    val name: String,
    val background: Color,
    val foreground: Color,
    val cursor: Color
)

object TerminalThemes {
    val TERMIUS = TerminalTheme("termius_dark", "Termius 深蓝", Color(0xFF141923), Color(0xFFD8DEE9), Color(0xFF35E28B))
    val GITHUB_LIGHT = TerminalTheme("github_light", "GitHub 亮", Color(0xFFFFFFFF), Color(0xFF24292F), Color(0xFF0969DA))
    val DRACULA = TerminalTheme("dracula", "Dracula", Color(0xFF282A36), Color(0xFFF8F8F2), Color(0xFF50FA7B))
    val ONE_DARK = TerminalTheme("one_dark", "One Dark", Color(0xFF282C34), Color(0xFFABB2BF), Color(0xFF528BFF))
    val MONOKAI = TerminalTheme("monokai", "Monokai", Color(0xFF272822), Color(0xFFF8F8F2), Color(0xFFA6E22E))
    val GITHUB_DARK = TerminalTheme("github_dark", "GitHub 深", Color(0xFF0D1117), Color(0xFFE6EDF3), Color(0xFF2F81F7))
    val FOLLOW_APP = TerminalTheme("follow_app", "跟随外观", TERMIUS.background, TERMIUS.foreground, TERMIUS.cursor)
    val ALL = listOf(TERMIUS, GITHUB_LIGHT, DRACULA, ONE_DARK, MONOKAI, GITHUB_DARK, FOLLOW_APP)
    fun byId(id: String): TerminalTheme = ALL.firstOrNull { it.id == id } ?: TERMIUS
}

/** 页面级语义色，供各屏幕直接取用（不写死 hex）。 */
data class Palette(
    val dark: Boolean,
    val preset: ThemePreset,
    val seed: ThemeSeed,
    val bg: Color,
    val surface: Color,
    val card: Color,
    val hairline: Color,        // 1px 细线
    val monoPanel: Color,       // 行内等宽面板底
    val codeBg: Color,          // 代码卡正文底
    val text: Color,
    val sub: Color,
    val userPill: Color,        // 用户消息药丸
    val onUserPill: Color,
    val accent: Color,          // 主色
    val accent2: Color,         // 次色（头像渐变用）
    val danger: Color,
    val good: Color,
    val warn: Color
) {
    /** 兼容旧屏幕的别名。 */
    val border: Color get() = hairline
    val bubble: List<Color> get() = listOf(accent, accent2)

    /** 主色调的柔和底：用于图标底、选中底、Hero 卡等。 */
    val soft: Color get() = lerp(accent, surface, if (dark) 0.82f else 0.88f)
}

fun paletteOf(presetId: String, dark: Boolean): Palette {
    val preset = ThemePresets.byId(presetId)
    val seed = if (dark) preset.dark else preset.light
    val hues = functionalHues[dark]!!
    return Palette(
        dark = dark,
        preset = preset,
        seed = seed,
        bg = seed.background,
        surface = seed.surface,
        card = seed.surface,
        hairline = seed.outlineVariant,
        monoPanel = seed.surfaceVariant.copy(alpha = 0.35f),
        codeBg = lerp(seed.surface, seed.surfaceVariant, 0.6f),
        text = seed.onSurface,
        sub = seed.onSurfaceVariant,
        userPill = if (dark) lerp(seed.primary, seed.surface, 0.72f) else lerp(seed.primary, seed.surface, 0.86f),
        onUserPill = if (dark) lerp(seed.primary, Color.White, 0.30f) else lerp(seed.primary, Color.Black, 0.45f),
        accent = seed.primary,
        accent2 = seed.secondary,
        danger = hues.getValue("danger"),
        good = hues.getValue("good"),
        warn = hues.getValue("warn")
    )
}

private val AppTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp
    ),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium)
)

/** 更圆润的全局形状 token（按钮、卡片、弹窗等）。 */
private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

private fun paletteFromScheme(cs: ColorScheme, dark: Boolean): Palette {
    val hues = functionalHues[dark]!!
    return Palette(
        dark = dark,
        preset = ThemePresets.DYNAMIC,
        seed = ThemeSeed(
            primary = cs.primary,
            secondary = cs.secondary,
            tertiary = cs.tertiary,
            background = cs.background,
            surface = cs.surface,
            surfaceVariant = cs.surfaceVariant,
            onSurface = cs.onSurface,
            onSurfaceVariant = cs.onSurfaceVariant,
            outline = cs.outline,
            outlineVariant = cs.outlineVariant
        ),
        bg = cs.background,
        surface = cs.surface,
        card = cs.surfaceContainerLow,
        hairline = cs.outlineVariant.copy(alpha = 0.6f),
        monoPanel = cs.surfaceVariant.copy(alpha = 0.5f),
        codeBg = lerp(cs.surface, cs.surfaceVariant, 0.55f),
        text = cs.onSurface,
        sub = cs.onSurfaceVariant,
        userPill = cs.primaryContainer,
        onUserPill = cs.onPrimaryContainer,
        accent = cs.primary,
        accent2 = cs.secondary,
        danger = hues.getValue("danger"),
        good = hues.getValue("good"),
        warn = hues.getValue("warn")
    )
}

@Composable
fun AgenticTheme(
    themeMode: String,
    presetId: String,
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val useDynamic = presetId == "dynamic" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val palette: Palette
    val colorScheme: ColorScheme
    if (useDynamic) {
        val dyn = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        palette = paletteFromScheme(dyn, dark)
        colorScheme = dyn
    } else {
        palette = paletteOf(presetId, dark)
        val s = palette.seed

        val container = lerp(s.primary, s.surface, if (dark) 0.78f else 0.86f)
        val onContainer = if (dark) lerp(s.primary, Color.White, 0.30f) else lerp(s.primary, Color.Black, 0.45f)
        val onPrimary = if (s.primary.luminance() > 0.5f) s.background else Color.White
        val error = palette.danger
        val scheme = if (dark) darkColorScheme() else lightColorScheme()
        colorScheme = scheme.copy(
            primary = s.primary,
            onPrimary = onPrimary,
            primaryContainer = container,
            onPrimaryContainer = onContainer,
            secondary = s.secondary,
            onSecondary = Color.White,
            tertiary = s.tertiary,
            onTertiary = Color.White,
            background = s.background,
            onBackground = s.onSurface,
            surface = s.surface,
            onSurface = s.onSurface,
            surfaceVariant = s.surfaceVariant,
            onSurfaceVariant = s.onSurfaceVariant,
            surfaceTint = if (dark) Color.Transparent else s.surface,
            surfaceContainerLowest = if (dark) lerp(s.background, Color.Black, 0.25f) else s.surface,
            surfaceContainerLow = if (dark) s.background else lerp(s.surface, s.background, 0.45f),
            surfaceContainer = if (dark) s.surface else s.background,
            surfaceContainerHigh = s.surfaceVariant,
            surfaceContainerHighest = lerp(s.surfaceVariant, s.onSurface, if (dark) 0.08f else 0.05f),
            inverseSurface = s.onSurface,
            inverseOnSurface = s.surface,
            outline = s.outline,
            outlineVariant = s.outlineVariant,
            error = error,
            onError = if (dark) lerp(error, Color.White, 0.3f) else lerp(error, Color.Black, 0.45f),
            errorContainer = lerp(error, s.surface, if (dark) 0.78f else 0.86f),
            onErrorContainer = if (dark) lerp(error, Color.White, 0.30f) else lerp(error, Color.Black, 0.45f),
            scrim = Color.Black
        )
    }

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
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}

val LocalPalette = staticCompositionLocalOf<Palette> { paletteOf("default", true) }
