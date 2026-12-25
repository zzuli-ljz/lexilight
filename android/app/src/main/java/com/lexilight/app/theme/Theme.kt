package com.lexilight.app.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/** 全局字号档位：仅缩放 sp 文本，dp 尺寸保持不变；上限 1.25 避免大字号挤压布局 */
data class LexiFontScale(val label: String, val scale: Float)

val LEXI_FONT_SCALES = listOf(
    LexiFontScale("小", 0.90f),
    LexiFontScale("标准", 1.00f),
    LexiFontScale("大", 1.12f),
    LexiFontScale("特大", 1.25f)
)

const val DEFAULT_FONT_SCALE = 1.00f

/** 将任意存储值吸附到最近的档位，避免异常值破坏排版 */
fun normalizeFontScale(raw: Float): Float =
    LEXI_FONT_SCALES.minByOrNull { kotlin.math.abs(it.scale - raw) }?.scale ?: DEFAULT_FONT_SCALE

/** 扩展语义色，供自绘组件统一读取，保证亮/暗主题协调 */
data class LexiColors(
    val bgCanvas: Color,
    val bgSurface: Color,
    val bgSurfaceAlt: Color,
    val brandPrimary: Color,
    val brandPrimarySoft: Color,
    val brandSecondary: Color,
    val brandAccent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textOnPrimary: Color,
    val outline: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val masteryNew: Color,
    val masteryLearning: Color,
    val masteryFamiliar: Color,
    val masteryMastered: Color
)

val LocalLexiColors = staticCompositionLocalOf { lexiLightColors() }

fun lexiLightColors() = LexiColors(
    LightBgCanvas, LightBgSurface, LightBgSurfaceAlt,
    LightBrandPrimary, LightBrandPrimarySoft, LightBrandSecondary, LightBrandAccent,
    LightTextPrimary, LightTextSecondary, LightTextOnPrimary, LightOutline,
    LightSuccess, LightWarning, LightDanger,
    LightMasteryNew, LightMasteryLearning, LightMasteryFamiliar, LightMasteryMastered
)

fun lexiDarkColors() = LexiColors(
    DarkBgCanvas, DarkBgSurface, DarkBgSurfaceAlt,
    DarkBrandPrimary, DarkBrandPrimarySoft, DarkBrandSecondary, DarkBrandAccent,
    DarkTextPrimary, DarkTextSecondary, DarkTextOnPrimary, DarkOutline,
    DarkSuccess, DarkWarning, DarkDanger,
    DarkMasteryNew, DarkMasteryLearning, DarkMasteryFamiliar, DarkMasteryMastered
)

/** 主题入口：darkTheme 切换时通过 animateColorAsState 平滑过渡在根层完成 */
@Composable
fun LexiTheme(darkTheme: Boolean, fontScale: Float = DEFAULT_FONT_SCALE, content: @Composable () -> Unit) {
    val lexi = if (darkTheme) lexiDarkColors() else lexiLightColors()
    // 全局字号：只改 fontScale（sp → px），不改 density，因此所有 dp 布局尺寸保持原样
    val baseDensity = LocalDensity.current
    val scaledDensity = remember(baseDensity.density, fontScale) {
        Density(density = baseDensity.density, fontScale = normalizeFontScale(fontScale))
    }
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = lexi.brandPrimary,
            onPrimary = lexi.textOnPrimary,
            secondary = lexi.brandSecondary,
            background = lexi.bgCanvas,
            surface = lexi.bgSurface,
            onBackground = lexi.textPrimary,
            onSurface = lexi.textPrimary,
            outline = lexi.outline,
            error = lexi.danger
        )
    } else {
        lightColorScheme(
            primary = lexi.brandPrimary,
            onPrimary = lexi.textOnPrimary,
            secondary = lexi.brandSecondary,
            background = lexi.bgCanvas,
            surface = lexi.bgSurface,
            onBackground = lexi.textPrimary,
            onSurface = lexi.textPrimary,
            outline = lexi.outline,
            error = lexi.danger
        )
    }
    CompositionLocalProvider(LocalLexiColors provides lexi, LocalDensity provides scaledDensity) {
        MaterialTheme(colorScheme = scheme, typography = LexiTypography, content = content)
    }
}

val LexiColor: LexiColors
    @Composable get() = LocalLexiColors.current
