package com.markpeek.ui.reader

import android.text.Spanned
import android.util.TypedValue
import android.widget.ScrollView
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.markpeek.MarkdownRenderer
import com.markpeek.MarkdownSourceReader
import io.noties.markwon.Markwon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * ScrollView 引用持有者：把正文视图暴露给 Activity 用于 onPause 保存阅读位置。
 */
class ReaderScrollHolder {
    var scrollView: ScrollView? = null
}

/**
 * 阅读页（2026-10-17 Compose 玻璃化重写）。
 *
 * 结构（统一玻璃设计铁律）：
 *  - 内容捕获层（layerBackdrop）：正文滚动视图——Markwon 渲染的 TextView（AndroidView）。
 *    层内自带不透明底色（画在 layerBackdrop 之后才进采样），否则玻璃重影脏斑。
 *    ⚠️ AndroidView 内容进不了 Compose 的 GraphicsLayer 录制，因此用自定义 onDraw
 *    “drawContent() + 手动补画 View”把正文喂进采样层；滚动时由 contentTick 触发重录。
 *  - 玻璃顶栏在捕获层之外（防自指循环 = 必崩）。
 */
@Composable
fun ReaderScreen(
    title: String,
    fileUri: String,
    textFilePath: String,
    initialFontSize: Float,
    initialScrollY: Int,
    onFontSizeChanged: (Float) -> Unit,
    onContentReady: () -> Unit,
    onBack: () -> Unit,
    scrollHolder: ReaderScrollHolder,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val dark = isSystemInDarkTheme()

    // ── 渲染状态 ──
    var rendered by remember { mutableStateOf<Spanned?>(null) }
    val rendererRef = remember { mutableStateOf<Markwon?>(null) }
    var loading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // ── 滚动 + 玻璃采样 ──
    val scrollViewState = remember { mutableStateOf<ScrollView?>(null) }
    val contentTick = remember { mutableIntStateOf(0) }

    // 正文 View 引用（onDraw 补画用）
    val contentViewState = remember { mutableStateOf<ScrollView?>(null) }

    // 稳定的 onDraw：录制时先写 Compose 内容（AndroidView 区域为空白），再手动把正文 View 补画进去
    val backdropOnDraw: ContentDrawScope.() -> Unit = remember {
        {
            drawContent()
            contentViewState.value?.let { v ->
                if (v.width > 0 && v.height > 0) {
                    val nc = drawContext.canvas.nativeCanvas
                    nc.save()
                    v.draw(nc)
                    nc.restore()
                }
            }
        }
    }
    val backdrop = rememberLayerBackdrop(onDraw = backdropOnDraw)

    // ── 正文加载（后台线程，结果回主线程） ──
    LaunchedEffect(fileUri, textFilePath) {
        loading = true
        errorMessage = null
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val source = MarkdownSourceReader.read(context, fileUri, textFilePath)
                val baseDir = documentBaseDir(fileUri, textFilePath)
                val renderer = MarkdownRenderer.create(context, baseDir)
                renderer to renderer.toMarkdown(source)
            }
        }
        result
            .onSuccess { (renderer, spanned) ->
                rendererRef.value = renderer
                rendered = spanned
            }
            .onFailure { errorMessage = it.message ?: "未知错误" }
        loading = false
    }

    // ── 字号状态（点击 ±2sp；持久化经回调交给 Activity） ──
    var fontSize by remember { mutableFloatStateOf(initialFontSize) }

    // 顶栏实测高度（含状态栏 inset + 外层 padding）。原因：AndroidView 的 factory 只在首次创建时
    // 执行一次，那一刻 Compose 往往还没拿到状态栏 insets（读到 0），顶部留白就少整整一个状态栏高度
    // → 正文第一行被顶栏压住（2026-10-29 实机问题）。改为由顶栏 onSizeChanged 上报真实高度。
    var topBarHeightPx by remember { mutableIntStateOf(0) }

    // 内容顶部留白：状态栏 + 顶栏高度 + 24dp（顶栏实测到之前用理论值兜底）
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val contentTopPad = with(density) {
        statusBarTop.roundToPx() + 56.dp.roundToPx() + 24.dp.roundToPx()
    }
    val contentGapPx = with(density) { 24.dp.roundToPx() }
    val contentHPad = with(density) { 20.dp.roundToPx() }
    val contentBottomPad = with(density) { 24.dp.roundToPx() }

    Box(
        Modifier
            .fillMaxSize()
            .background(if (dark) Color(0xFF121212) else Color(0xFFF5F7FA))
    ) {
        // ── 内容捕获层（正文） ──
        Box(
            Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop)
                // 底色必须画在 layerBackdrop 之后（录制的是其后修饰符链）——采样不透明，
                // 否则玻璃身后锐利正文透出 + 模糊采样叠加 = 重影脏斑
                .background(if (dark) Color(0xFF121212) else Color(0xFFF5F7FA))
                // 滚动计数：滚动时重绘本节点 → 玻璃采样层重录（正文画面实时更新）
                .drawWithContent {
                    contentTick.intValue
                    drawContent()
                }
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val tv = TextView(ctx).apply {
                        setTextIsSelectable(true)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, initialFontSize)
                        setLineSpacing(0f, 1.6f)
                        setTextColor(if (dark) 0xFFE6E6E6.toInt() else 0xFF1A1A2E.toInt())
                        setPadding(contentHPad, contentTopPad, contentHPad, contentBottomPad)
                    }
                    ScrollView(ctx).apply {
                        setFillViewport(true)
                        addView(tv)
                        // 2026-10-29 修：玻璃里的画面和正文对不上（实机）。
                        // 原来用 setOnScrollChangeListener 抬 tick——它只在 scrollTo 时回调，与 Compose 重绘不一定同帧，
                        // 采样层录到的可能是上一帧位置。改成绘制前检查滚动位置：变了就抬 tick，
                        // 保证录制采样层的时机紧跟本帧滚动位置。
                        var lastSyncScrollY = 0
                        viewTreeObserver.addOnPreDrawListener {
                            val y = scrollY
                            if (y != lastSyncScrollY) {
                                lastSyncScrollY = y
                                contentTick.intValue++
                            }
                            true
                        }
                    }.also { sv ->
                        scrollViewState.value = sv
                        contentViewState.value = sv
                        scrollHolder.scrollView = sv
                    }
                },
                update = { sv ->
                    val tv = sv.getChildAt(0) as TextView
                    // 顶部留白按顶栏实测高度走（测到之前用理论值兜底）——见 topBarHeightPx 注释
                    val topPad = if (topBarHeightPx > 0) topBarHeightPx + contentGapPx else contentTopPad
                    if (tv.paddingTop != topPad || tv.paddingLeft != contentHPad) {
                        tv.setPadding(contentHPad, topPad, contentHPad, contentBottomPad)
                    }
                    // 字号实时生效
                    if (tv.textSize != fontSize) tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSize)
                    // 渲染正文（只做一次）
                    val spanned = rendered
                    if (spanned != null && tv.tag != RENDERED_TAG) {
                        rendererRef.value?.setParsedMarkdown(tv, spanned)
                        tv.tag = RENDERED_TAG
                        onContentReady()
                        // 恢复阅读位置：先跳一次，等图片异步解码后再补一次（高度稳定前可能被夹断）
                        if (initialScrollY > 0) {
                            sv.post { sv.scrollTo(0, initialScrollY) }
                            sv.viewTreeObserver.addOnGlobalLayoutListener(
                                object : android.view.ViewTreeObserver.OnGlobalLayoutListener {
                                    override fun onGlobalLayout() {
                                        sv.scrollTo(0, initialScrollY)
                                        if (sv.height > 0) {
                                            sv.viewTreeObserver.removeOnGlobalLayoutListener(this)
                                        }
                                    }
                                }
                            )
                        }
                    }
                    // 错误状态
                    val err = errorMessage
                    if (err != null && tv.tag != ERROR_TAG) {
                        tv.text = context.getString(com.markpeek.R.string.load_error_reason, err)
                        tv.tag = ERROR_TAG
                    }
                }
            )
        }

        // ── 玻璃顶栏（捕获层之外） ──
        Box(
            Modifier
                .align(Alignment.TopCenter)
                // 实测顶栏总占位（状态栏 inset + 6dp + 胶囊高）。必须写在 statusBarsPadding 之前，
                // 回调拿到的才是含 padding 的整体高度，正文留白直接用它。
                .onSizeChanged { topBarHeightPx = it.height }
                .statusBarsPadding()
                .padding(start = 8.dp, end = 8.dp, top = 6.dp)
        ) {
            ReaderTopBar(
                title = title,
                backdrop = backdrop,
                scrollTick = contentTick.intValue,
                fontSize = fontSize,
                onFontDec = {
                    val n = (fontSize - READER_FONT_STEP).coerceAtLeast(READER_FONT_MIN)
                    if (n != fontSize) {
                        fontSize = n
                        onFontSizeChanged(n)
                    }
                },
                onFontInc = {
                    val n = (fontSize + READER_FONT_STEP).coerceAtMost(READER_FONT_MAX)
                    if (n != fontSize) {
                        fontSize = n
                        onFontSizeChanged(n)
                    }
                },
                onBack = onBack
            )
        }

        // ── 加载指示 ──
        if (loading) {
            CircularProgressIndicator(Modifier.align(Alignment.Center))
        }
    }
}

private const val RENDERED_TAG = "markpeek_rendered"
private const val ERROR_TAG = "markpeek_error"

/** 文档所在目录 —— 相对路径图片的解析基准（与原 ReaderActivity 逻辑一致） */
private fun documentBaseDir(fileUri: String, textFilePath: String): File? {
    if (textFilePath.isNotEmpty()) return File(textFilePath).parentFile
    val uri = android.net.Uri.parse(fileUri)
    if (uri.scheme == "file") return uri.path?.let { File(it).parentFile }
    return null
}
