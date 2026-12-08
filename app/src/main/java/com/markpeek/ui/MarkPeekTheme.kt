package com.markpeek.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle

/**
 * 边缘光统一口径（2026-11-08）：
 * 白色 + Plus 相加，0.15dp 芯 / 0.8dp 模糊 / alpha 1.0 / 光角 40° / falloff 1.5。
 *
 * Plus 是相加混合，只在下层有明暗内容处显形；纯白底上看不见，不是参数错。
 */
fun glassHighlight(): Highlight = Highlight(
    width = 0.15f.dp,
    blurRadius = 0.8f.dp,
    alpha = 1.0f,
    style = HighlightStyle.Default(
        color = Color.White,
        blendMode = BlendMode.Plus,
        angle = 40f,
        falloff = 1.5f
    )
)

/**
 * MarkPeek Compose 主题（2026-10-17 玻璃化重写）。
 *
 * 色板与 res/values/colors.xml、values-night/colors.xml 对齐；
 * 深/浅色跟随系统（与 AppCompat DayNight 行为一致）。
 */
@Composable
fun MarkPeekTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    MaterialTheme(
        colorScheme = if (dark) {
            darkColorScheme(
                primary = Color(0xFF64B5F6),
                background = Color(0xFF121212),
                surface = Color(0xFF1E1E1E),
                onSurface = Color(0xFFE6E6E6),
            )
        } else {
            lightColorScheme(
                primary = Color(0xFF1976D2),
                background = Color(0xFFF5F7FA),
                surface = Color(0xFFFFFFFF),
                onSurface = Color(0xFF1A1A2E),
            )
        },
        content = content
    )
}

/**
 * 玻璃档颜色（统一玻璃设计 · MarkPeek 版，2026-10-24 实机验收口径）。
 *
 * 亮玻璃：白膜 0x26（15%，白纸底上不再像透明塑料）+ 深色前景；
 * 暗玻璃：**黑膜 0x66（40%）**——深色纸(#121212)上压暗成实心深玻璃，正文字不再透出（2026-10-29 定：
 * 跟随深色，深色模式下换深色膜；原微亮白膜 0x1A 实机观感=透明洞）。
 *
 * 已否决口径：亮膜 0x40（25%）——糊感档，勿改回。
 */
object GlassColors {
    /** 亮玻璃表面膜（白 15%） */
    val LightSurface = Color(0x26FFFFFF)
    /** 亮玻璃前景（深色档） */
    val LightForeground = Color(0xFF3A3A3A)

    /** 暗玻璃表面膜（白 20% 雾面）—— Win7 Aero 那种淡淡磨砂：比深纸(#121212)略亮，
     *  底下文字被糊成柔光而不是灰糊脏斑（2026-10-29 实机否决：黑膜 0x66 + blur8 = 脏） */
    val DarkSurface = Color(0x33FFFFFF)
    /** 暗玻璃前景（浅色档） */
    val DarkForeground = Color(0xFFE6E6E6)
}
