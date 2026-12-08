package com.markpeek

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.markpeek.ui.MarkPeekTheme
import com.markpeek.ui.reader.READER_FONT_DEFAULT
import com.markpeek.ui.reader.ReaderScreen
import com.markpeek.ui.reader.ReaderScrollHolder

/**
 * 阅读器界面 — 渲染 Markdown 文件（2026-10-17 玻璃化重写为 Compose）。
 *  - 普通 .md 文件（打开后复制到内部缓存的 file:// 路径）
 *  - .textpack 文件（TextBundle 压缩格式，解压后渲染图文）
 *
 * 正文读取/解析/渲染在 ReaderScreen 协程内后台执行，主线程只负责显示；
 * 阅读位置与字号记忆通过 HistoryManager / SharedPreferences 持久化。
 */
class ReaderActivity : AppCompatActivity() {

    private lateinit var historyManager: HistoryManager
    private lateinit var prefs: SharedPreferences
    private val scrollHolder = ReaderScrollHolder()

    /** SAF content:// URI（普通 .md）或 .textpack 的原始 URI（用于历史记录） */
    private var fileUri: String = ""
    /** .textpack 解压后正文文件的本地路径 */
    private var textFilePath: String = ""

    /** 正文是否已经显示过：没显示过就不要用 scrollY=0 覆盖历史阅读位置 */
    private var contentShown = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()       // 玻璃设计：内容延伸到系统栏，状态栏透明
        super.onCreate(savedInstanceState)
        SystemBars.apply(this)

        fileUri = intent.getStringExtra(EXTRA_FILE_URI) ?: ""
        textFilePath = intent.getStringExtra(EXTRA_TEXT_FILE_PATH) ?: ""

        historyManager = HistoryManager(this)
        prefs = getSharedPreferences(PREFS_READER, MODE_PRIVATE)

        val title = resolveTitle()
        val initialFontSize = prefs.getFloat(KEY_FONT_SIZE, READER_FONT_DEFAULT)
        val initialScrollY = historyManager.getHistoryByPath(fileUri)?.readPosition ?: 0

        setContent {
            MarkPeekTheme {
                ReaderScreen(
                    title = title,
                    fileUri = fileUri,
                    textFilePath = textFilePath,
                    initialFontSize = initialFontSize,
                    initialScrollY = initialScrollY,
                    onFontSizeChanged = { n -> prefs.edit().putFloat(KEY_FONT_SIZE, n).apply() },
                    onContentReady = { contentShown = true },
                    onBack = { onBackPressedDispatcher.onBackPressed() },
                    scrollHolder = scrollHolder
                )
            }
        }
    }

    /** 根据模式确定标题 */
    private fun resolveTitle(): String {
        // 优先用原始文件 URI 解析显示名
        val uri = Uri.parse(fileUri)

        // file:// URI：直接从路径取文件名
        if (uri.scheme == "file") {
            return uri.lastPathSegment ?: getString(R.string.title_reader)
        }

        // content:// URI：通过 ContentResolver 查询
        return try {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIndex >= 0) cursor.getString(nameIndex) else null
            } ?: getString(R.string.title_reader)
        } catch (e: Exception) {
            getString(R.string.title_reader)
        }
    }

    private fun saveReadPosition(position: Int) {
        val history = historyManager.getHistoryByPath(fileUri)
        if (history != null) {
            historyManager.insertOrUpdate(history.copy(
                readPosition = position,
                lastReadTime = System.currentTimeMillis()
            ))
        }
    }

    override fun onPause() {
        super.onPause()
        if (contentShown) scrollHolder.scrollView?.let { saveReadPosition(it.scrollY) }
    }

    override fun onDestroy() {
        if (contentShown) scrollHolder.scrollView?.let { saveReadPosition(it.scrollY) }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_FILE_URI = "file_uri"
        const val EXTRA_TEXT_FILE_PATH = "text_file_path"
        private const val PREFS_READER = "reader_prefs"
        private const val KEY_FONT_SIZE = "font_size"

        /** 统一的启动 Intent，避免各处手写 extra key */
        fun intent(context: Context, fileUri: String, textFilePath: String = ""): Intent =
            Intent(context, ReaderActivity::class.java).apply {
                putExtra(EXTRA_FILE_URI, fileUri)
                if (textFilePath.isNotEmpty()) putExtra(EXTRA_TEXT_FILE_PATH, textFilePath)
            }
    }
}
