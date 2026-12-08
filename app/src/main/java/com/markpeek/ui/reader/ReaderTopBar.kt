package com.markpeek.ui.reader

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.markpeek.ui.GlassColors
import com.markpeek.ui.glassHighlight
import com.markpeek.ui.rememberGrainPaint
import androidx.compose.ui.graphics.Color

/** 阅读器正文字号范围与步进（sp） */
const val READER_FONT_MIN = 14f
const val READER_FONT_MAX = 30f
const val READER_FONT_STEP = 2f
const val READER_FONT_DEFAULT = 16f

/**
 * 悬浮玻璃顶栏（阅读页）：返回 · 标题 · 字号 A− / A+。
 *
 * 统一玻璃口径（2026-10-29 实机定版）：vibrancy + **blur(2.5dp)** + lens(12,24) + **颗粒层**、无深度无色散、无描边；
 * （磨砂档演进：2dp 太清 → 8dp 糊成脏斑 → 4dp 仍偏脏 → **2.5dp + 噪点颗粒**；磨砂质感靠颗粒不靠大模糊。
 *  颗粒实现见 `ui/GlassGrain.kt`：96×96 随机 alpha 噪点 + BitmapShader REPEAT，深底白颗粒/浅底黑颗粒。主页胶囊仍是 2dp=小圆件档）
 * 膜色见 GlassColors——亮=白 15%（0x26）、暗=**白 20% 雾面（0x33，Win7 Aero 口径）**；
 * 已否决：blur(12dp)+lens(24,24)+深度+色散（实机过糊）、暗色微亮白膜 0x1A（实机=透明洞）。
 *
 * @param scrollTick 正文滚动计数——滚动时强制本栏重绘，把新的正文画面重录进玻璃采样层
 */
@Composable
fun ReaderTopBar(
    title: String,
    backdrop: Backdrop,
    scrollTick: Int,
    fontSize: Float,
    onFontDec: () -> Unit,
    onFontInc: () -> Unit,
    onBack: () -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val fg = if (dark) GlassColors.DarkForeground else GlassColors.LightForeground
    val shape = RoundedCornerShape(16.dp)
    // 磨砂颗粒画笔（噪点纹理，见 GlassGrain.kt）
    val grainPaint = rememberGrainPaint(dark)

    Row(
        Modifier
            .fillMaxWidth()
            .drawBackdrop(
                backdrop = backdrop,
                shape = { shape },
                effects = {
                    vibrancy()
                    // 2026-10-29 定档：磨砂靠颗粒质感，不靠大模糊（2dp 太清→8dp 脏→4dp 仍偏脏→2.5dp）
                    blur(2.5f.dp.toPx())
                    lens(12f.dp.toPx(), 24f.dp.toPx())
                },
                highlight = { glassHighlight() },
                onDrawSurface = {
                    drawRect(if (dark) GlassColors.DarkSurface else GlassColors.LightSurface)
                    // 颗粒层：噪点平铺出磨砂质感；画布已按 shape 裁剪，不会溢出玻璃边缘
                    drawIntoCanvas { canvas ->
                        canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, grainPaint)
                    }
                }
            )
            // 读滚动计数：滚动时本节点重绘 → 玻璃重新采样（正文画面实时随滚动更新）
            .drawWithContent {
                scrollTick
                drawContent()
            }
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GlassKey(onClick = onBack) {
            Icon(
                Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = "返回",
                modifier = Modifier.size(20.dp),
                tint = fg
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = fg,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.width(6.dp))
        GlassKey(enabled = fontSize > READER_FONT_MIN, onClick = onFontDec) {
            Text(
                "A-",
                color = if (fontSize > READER_FONT_MIN) fg else fg.copy(alpha = 0.35f),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.width(2.dp))
        GlassKey(enabled = fontSize < READER_FONT_MAX, onClick = onFontInc) {
            Text(
                "A+",
                color = if (fontSize < READER_FONT_MAX) fg else fg.copy(alpha = 0.35f),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/**
 * 玻璃面上的按压按钮（"Duang" 弹簧反馈：按下 0.88、松手回弹，无 ripple）。
 */
@Composable
private fun GlassKey(
    enabled: Boolean = true,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = 900f),
        label = "duang"
    )

    Box(
        Modifier
            .size(40.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
