package com.markpeek.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.util.Random

/**
 * 磨砂颗粒（grain）画笔 —— 2026-10-29 定版：磨砂用颗粒质感，糊成一片就是脏。
 *
 * backdrops 库的 blur 只做高斯模糊，做不出磨砂的颗粒质感。做法是叠一层随机噪点纹理：
 *  - 96×96 的 ARGB 位图，每像素随机 alpha（0..23，平均约 4.5%），颜色按主题取（深底白颗粒 / 浅底黑颗粒）
 *  - BitmapShader + TileMode.REPEAT 平铺，避免整块纹理被看出边界
 *  - isAntiAlias = false：颗粒要硬边，抗锯齿会把它糊回"雾"
 *
 * 使用：drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) }
 * —— 调用点在 drawBackdrop 的 onDrawSurface 内，画布已按 shape 裁剪，不会溢出玻璃边缘。
 */
@Composable
fun rememberGrainPaint(dark: Boolean): Paint = remember(dark) {
    val size = 96
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val rnd = Random(20261029L)
    val px = IntArray(size * size)
    // 深色底用白颗粒提亮，浅色底用黑颗粒压暗；alpha 压得很低，只有细微质感
    val rgb = if (dark) 0x00FFFFFF else 0x00000000
    for (i in px.indices) {
        val a = rnd.nextInt(24)
        px[i] = (a shl 24) or rgb
    }
    bmp.setPixels(px, 0, size, 0, 0, size, size)
    Paint().apply {
        shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        isAntiAlias = false
    }
}
