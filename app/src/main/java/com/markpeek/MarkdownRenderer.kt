package com.markpeek

import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.LineBackgroundSpan
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.LinkResolver
import io.noties.markwon.LinkResolverDef
import io.noties.markwon.Markwon
import io.noties.markwon.MarkwonConfiguration
import io.noties.markwon.core.MarkwonTheme
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.ext.tables.TableTheme
import io.noties.markwon.html.HtmlPlugin
import io.noties.markwon.image.ImagesPlugin
import io.noties.markwon.image.destination.ImageDestinationProcessor
import io.noties.markwon.image.file.FileSchemeHandler
import io.noties.markwon.movement.MovementMethodPlugin
import java.io.File

/**
 * Markwon 渲染器工厂。
 *
 * 把插件组合、深浅色主题、图片地址解析、链接点击统一收口到这里，ReaderActivity 只负责调度。
 * 所有颜色都取自 @color/md_* 资源，因此渲染结果会随系统深浅色自动切换。
 */
object MarkdownRenderer {

    /**
     * @param baseDir 文档所在目录。相对路径的图片（TextBundle 的 `assets/x.png` 等）会解析到该目录下；
     *                传 null 时相对路径保持原样（无法加载）。
     */
    fun create(context: Context, baseDir: File?): Markwon = Markwon.builder(context)
        .usePlugin(StrikethroughPlugin.create())
        .usePlugin(createTablePlugin(context))
        .usePlugin(HtmlPlugin.create())
        .usePlugin(createImagesPlugin())
        // 布局里 textIsSelectable="true" 会占用 movementMethod，必须显式挂载，否则链接点不动
        .usePlugin(MovementMethodPlugin.link())
        .usePlugin(createStylePlugin(context, baseDir))
        .build()

    /** 插件/主题/配置相关的定制集中在一个插件里 */
    private fun createStylePlugin(context: Context, baseDir: File?): AbstractMarkwonPlugin =
        object : AbstractMarkwonPlugin() {
            override fun configureTheme(builder: MarkwonTheme.Builder) {
                builder
                    .linkColor(resolveColor(context, R.color.md_link))
                    .codeTextColor(resolveColor(context, R.color.md_code_text))
                    .codeBackgroundColor(resolveColor(context, R.color.md_code_bg))
                    .codeBlockTextColor(resolveColor(context, R.color.md_code_block_text))
                    .codeBlockBackgroundColor(resolveColor(context, R.color.md_code_block_bg))
                    .blockQuoteColor(resolveColor(context, R.color.md_quote_bar))
                    .thematicBreakColor(resolveColor(context, R.color.md_rule))
                    .listItemColor(resolveColor(context, R.color.md_list_item))
                    // 2026-10-29：去掉 Markwon 默认给 H1/H2 画的下划线（实机观感"三根线、样式丑"）
                    .headingBreakHeight(0)
                    // 引用块用 3dp 竖条 + 稍微收窄的左边距（默认 4dp 偏粗）
                    .blockQuoteWidth((3 * context.resources.displayMetrics.density).toInt())
            }

            override fun configureConfiguration(builder: MarkwonConfiguration.Builder) {
                builder.imageDestinationProcessor(LocalImageDestinationProcessor(baseDir))
                builder.linkResolver(SafeLinkResolver(context))
            }

            // 引用块淡底 + 圆角（Markwon 只画左侧竖条，没有底色）
            override fun afterSetText(textView: TextView) {
                applyQuoteBackground(context, textView)
            }
        }

    /**
     * 给引用块铺淡色圆角底（2026-10-29 调整：参考 Notion/Typora 的引用块样式）。
     *
     * Markwon 的 BlockQuoteSpan 是 ReplacementSpan，只负责左侧竖条和缩进，没有背景能力；
     * 这里在它覆盖的字符范围上再叠一个 [QuoteBgSpan]（LineBackgroundSpan）：
     * 逐行画背景，首行画上圆角、末行画下圆角、中间行直角并上下各探 1px 避免行间缝隙。
     * 竖条由 BlockQuoteSpan 后画，压在底色之上，所以底色不会盖住竖线。
     */
    private fun applyQuoteBackground(context: Context, textView: TextView) {
        val text = textView.text as? Spanned ?: return
        // 已经处理过就不再套（防止 setText 触发重入）
        if (text.getSpans(0, text.length, QuoteBgSpan::class.java).isNotEmpty()) return

        val ranges = mutableListOf<IntArray>()
        for (span in text.getSpans(0, text.length, Any::class.java)) {
            if (span.javaClass.name == "io.noties.markwon.core.spans.BlockQuoteSpan") {
                val s = text.getSpanStart(span)
                val e = text.getSpanEnd(span)
                if (s in 0 until e) ranges.add(intArrayOf(s, e))
            }
        }
        if (ranges.isEmpty()) return

        val d = context.resources.displayMetrics.density
        val bg = ContextCompat.getColor(context, R.color.md_quote_bg)
        val sb = SpannableStringBuilder(text)
        for (r in ranges) {
            sb.setSpan(
                QuoteBgSpan(
                    bgColor = bg,
                    radius = 8f * d,
                    padRight = 6f * d,
                    padV = 4f * d,
                    spanStart = r[0],
                    spanEnd = r[1],
                ),
                r[0], r[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        textView.setText(sb)
    }

    /** 引用块底色的逐行绘制（首行上圆角 / 末行下圆角 / 中间行直角）。 */
    private class QuoteBgSpan(
        bgColor: Int,
        private val radius: Float,
        private val padRight: Float,
        private val padV: Float,
        private val spanStart: Int,
        private val spanEnd: Int,
    ) : LineBackgroundSpan {

        private val paint = Paint().apply {
            color = bgColor
            isAntiAlias = true
        }
        private val path = Path()
        private val rect = RectF()

        override fun drawBackground(
            canvas: Canvas,
            p: Paint,
            left: Int,
            right: Int,
            top: Int,
            baseline: Int,
            bottom: Int,
            text: CharSequence,
            start: Int,
            end: Int,
            lineNumber: Int,
        ) {
            val first = start <= spanStart
            val last = end >= spanEnd
            rect.set(
                left.toFloat(),
                if (first) top - padV else top - 1f,
                right + padRight,
                if (last) bottom + padV else bottom + 1f,
            )
            if (first && last) {
                canvas.drawRoundRect(rect, radius, radius, paint)
                return
            }
            val radii = when {
                first -> floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
                last -> floatArrayOf(0f, 0f, 0f, 0f, radius, radius, radius, radius)
                else -> null
            }
            if (radii == null) {
                canvas.drawRect(rect, paint)
            } else {
                path.reset()
                path.addRoundRect(rect, radii, Path.Direction.CW)
                canvas.drawPath(path, paint)
            }
        }
    }

    private fun createTablePlugin(context: Context): TablePlugin {
        val tableTheme = TableTheme.buildWithDefaults(context)
            .tableBorderColor(resolveColor(context, R.color.md_table_border))
            .tableHeaderRowBackgroundColor(resolveColor(context, R.color.md_table_header_bg))
            .tableOddRowBackgroundColor(Color.TRANSPARENT)
            .tableEvenRowBackgroundColor(Color.TRANSPARENT)
            .build()
        return TablePlugin.create(tableTheme)
    }

    private fun createImagesPlugin(): ImagesPlugin = ImagesPlugin.create { plugin ->
        // 只注册本地文件处理器：应用没有 INTERNET 权限，网络图片既加载不了也不需要加载
        plugin.addSchemeHandler(FileSchemeHandler.create())
    }

    private fun resolveColor(context: Context, colorRes: Int): Int =
        ContextCompat.getColor(context, colorRes)

    /**
     * 相对路径图片 → 文档目录下的绝对 file:// 地址。
     *
     * 作用在解析后的图片目标上（不是对原文做正则替换），所以代码块/行内代码里的图片写法不会被改坏，
     * HTML 的 `<img src="...">` 同样适用。
     */
    private class LocalImageDestinationProcessor(private val baseDir: File?) : ImageDestinationProcessor() {

        override fun process(destination: String): String {
            val target = destination.trim()
            if (baseDir == null || target.isEmpty()) return target
            // 已经带 scheme（http:、file:、data: 等）或协议相对地址的，交给 Markwon 原有逻辑
            if (isAbsolute(target)) return target

            val file = if (target.startsWith("/")) File(target) else File(baseDir, target)
            // 目录穿越保护：只允许文档目录内的文件
            if (!isInsideBaseDir(file)) return target
            return Uri.fromFile(file).toString()
        }

        private fun isInsideBaseDir(file: File): Boolean {
            val base = baseDir ?: return false
            return try {
                file.canonicalPath.startsWith(base.canonicalPath + File.separator)
            } catch (_: Exception) {
                false
            }
        }

        private fun isAbsolute(target: String): Boolean =
            target.startsWith("//") || ABSOLUTE_URI.matches(target)

        companion object {
            /** `scheme:` 形式的前缀，例如 file:、http:、https:、data:、content: */
            private val ABSOLUTE_URI = Regex("^[a-zA-Z][a-zA-Z0-9+.\\-]*:")
        }
    }

    /** 链接点击兜底：设备上没有能处理该链接的应用时提示，而不是崩溃 */
    private class SafeLinkResolver(private val context: Context) : LinkResolver {

        private val delegate = LinkResolverDef()

        override fun resolve(view: View, link: String) {
            try {
                delegate.resolve(view, link)
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, R.string.link_unavailable, Toast.LENGTH_SHORT).show()
            }
        }
    }
}
