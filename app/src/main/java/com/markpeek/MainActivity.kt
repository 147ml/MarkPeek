package com.markpeek

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.mutableStateOf
import com.markpeek.ui.MarkPeekTheme
import com.markpeek.ui.home.HomeScreen
import java.io.File

/**
 * 主界面 - 显示历史文件列表，支持打开 .md / .textpack 文件（2026-10-17 Compose 玻璃化重写）
 */
class MainActivity : AppCompatActivity() {

    private lateinit var historyManager: HistoryManager

    /** 历史列表状态（Compose 可观测） */
    private val historyState = mutableStateOf<List<HistoryItem>>(emptyList())

    /** 当前打开的 .textpack 解压目录标记（仅用于旧版兼容） */
    private var activeTextPackDir: File? = null

    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let { handlePickedFile(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()       // 玻璃设计：内容延伸到系统栏，状态栏透明
        super.onCreate(savedInstanceState)
        SystemBars.apply(this)

        historyManager = HistoryManager(this)
        loadHistory()

        setContent {
            MarkPeekTheme {
                HomeScreen(
                    history = historyState.value,
                    onOpenItem = { entry ->
                        if (entry.isAvailable) {
                            openFileFromHistory(entry)
                        } else {
                            showFileDeletedDialog(entry)
                        }
                    },
                    onDeleteItems = { items -> deleteHistoryItems(items) },
                    onPickFile = { showFilePicker() }
                )
            }
        }

        // 处理外部应用打开/分享请求
        handleViewIntent(intent)
        handleSendIntent(intent)
    }

    /**
     * 其他应用通过 "打开方式" 启动时接收 intent。
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleViewIntent(intent)
        handleSendIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        dedupeHistory()
        loadHistory()
    }

    /**
     * 历史去重（幂等）：同一个文件被反复打开会留下多个缓存副本（文件名、文件名_1、文件名_2…）和多条记录。
     *
     * 判定依据是**文件内容 MD5**，不是文件名：
     *  · 内容完全相同 → 同一个文件，保留最近阅读的那条，其余条目和缓存副本清掉；
     *  · 同名但内容不同 → 两个不同的文件，各自保留（不会被合并）；
     *  · content:// 记录、文件已丢失的记录不参与合并。
     */
    private fun dedupeHistory() {
        val all = historyManager.getAllHistory()
        if (all.size < 2) return
        val byDigest = HashMap<String, MutableList<HistoryItem>>()
        for (item in all) {
            val uri = Uri.parse(item.filePath)
            if (uri.scheme != "file") continue
            val f = File(uri.path ?: "")
            if (!f.exists() || f.length() == 0L) continue
            val key = md5Of(f.readBytes())
            byDigest.getOrPut(key) { mutableListOf() }.add(item)
        }
        var changed = false
        for (group in byDigest.values) {
            if (group.size <= 1) continue
            val keep = group.maxByOrNull { it.lastReadTime } ?: continue
            for (item in group) {
                if (item.id == keep.id) continue
                historyManager.delete(item)
                val f = File(Uri.parse(item.filePath).path ?: "")
                // 只清理我们自己缓存目录里的副本，别的不动
                if (f.parentFile?.name == "md_cache") f.delete()
                changed = true
            }
        }
        if (changed) loadHistory()
    }

    /** 读取历史并刷新列表（Compose 状态） */
    private fun loadHistory() {
        historyState.value = historyManager.getAllHistory()
    }

    /** 多选删除（原底部操作栏删除逻辑）：确认 → 清理缓存/解压文件 → 删记录 */
    private fun deleteHistoryItems(selected: List<HistoryItem>) {
        if (selected.isEmpty()) return
        val count = selected.size
        AlertDialog.Builder(this)
            .setTitle("删除记录")
            .setMessage("确定删除选中的 $count 条阅读记录吗？")
            .setPositiveButton("删除") { _, _ ->
                for (item in selected) {
                    // 清理内部缓存文件
                    if (item.filePath.startsWith("file://")) {
                        val cached = File(Uri.parse(item.filePath).path ?: "")
                        if (cached.parentFile?.name == "md_cache" && cached.exists()) {
                            cached.delete()
                        }
                    }
                    // 清理持久化的解压文件
                    if (item.extractDirPath.isNotEmpty()) {
                        TextPackExtractor.cleanup(File(item.extractDirPath))
                    }
                    historyManager.delete(item)
                }
                loadHistory()
                Toast.makeText(this, "已删除 $count 条记录", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ─────────────── 外部应用打开 ───────────────

    /**
     * 处理其他应用通过 "打开方式" 发送的 ACTION_VIEW 请求。
     */
    private fun handleViewIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return

        // 持久化读取权限（系统通过 FLAG_GRANT_READ_URI_PERMISSION 授予临时权限）
        takePersistUriPermission(uri)

        // 获取文件名
        val fileName = getFileName(uri)
        if (fileName == "未知文件") {
            Toast.makeText(this, "无法识别文件", Toast.LENGTH_SHORT).show()
            return
        }

        // 分流
        if (fileName.endsWith(".textpack", ignoreCase = true)) {
            openTextPack(uri, fileName)
        } else if (fileName.endsWith(".md", ignoreCase = true) ||
                   fileName.endsWith(".markdown", ignoreCase = true) ||
                   fileName.endsWith(".mkd", ignoreCase = true)) {
            openMdFile(uri, fileName)
        }
    }

    /**
     * 处理其他应用通过 "分享到" 发送的 ACTION_SEND 请求。
     */
    private fun handleSendIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action != Intent.ACTION_SEND) return

        // 分享文件：EXTRA_STREAM
        val uri = if (intent.hasExtra(Intent.EXTRA_STREAM)) {
            val extra = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            extra
        } else {
            null
        }

        if (uri != null) {
            takePersistUriPermission(uri)
            val fileName = getFileName(uri)
            if (fileName == "未知文件") {
                Toast.makeText(this, "无法识别文件", Toast.LENGTH_SHORT).show()
                return
            }
            if (fileName.endsWith(".textpack", ignoreCase = true)) {
                openTextPack(uri, fileName)
            } else if (fileName.endsWith(".md", ignoreCase = true) ||
                       fileName.endsWith(".markdown", ignoreCase = true) ||
                       fileName.endsWith(".mkd", ignoreCase = true)) {
                openMdFile(uri, fileName)
            }
        } else {
            // 分享文本：EXTRA_TEXT
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
            if (!sharedText.isNullOrBlank()) {
                // 写入临时文件再打开
                val fileName = "分享内容.md"
                val file = File(cacheDir, fileName)
                file.writeText(sharedText)
                openMdFile(Uri.fromFile(file), fileName)
            }
        }
    }

    // ─────────────── 文件选择 ───────────────

    private fun showFilePicker() {
        filePickerLauncher.launch(arrayOf("*/*"))
    }

    /**
     * 处理选中的文件：校验文件头魔数后分流。
     */
    private fun handlePickedFile(uri: Uri) {
        val fileName = getFileName(uri)

        // 验证文件头，防止误开非支持文件导致卡死
        if (!validateFileHeader(uri, fileName)) {
            Toast.makeText(this, "格式不匹配：$fileName", Toast.LENGTH_LONG).show()
            return
        }

        if (fileName.endsWith(".textpack", ignoreCase = true)) {
            openTextPack(uri, fileName)
        } else {
            openMdFile(uri, fileName)
        }
    }

    /** 验证文件头：.textpack 需 ZIP 魔数，.md 需无空字节 */
    private fun validateFileHeader(uri: Uri, fileName: String): Boolean {
        return try {
            contentResolver.openInputStream(uri)?.use { stream ->
                if (fileName.endsWith(".textpack", ignoreCase = true)) {
                    val header = ByteArray(4)
                    stream.read(header) >= 4 &&
                        header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() &&
                        header[2] == 0x03.toByte() && header[3] == 0x04.toByte()
                } else {
                    val buf = ByteArray(512)
                    val read = stream.read(buf)
                    if (read <= 0) false
                    else buf.take(read).none { it == 0x00.toByte() }
                }
            } ?: false
        } catch (e: Exception) {
            false
        }
    }

    // ─────────────── .textpack 文件处理 ───────────────

    private fun openTextPack(uri: Uri, fileName: String) {
        try {
            val stableDir = TextPackExtractor.getStableExtractDir(this, uri.toString())
            val content: TextPackContent

            if (TextPackExtractor.isExtracted(stableDir)) {
                // 已解压过，直接复用
                val textFile = File(stableDir, "text.markdown")
                if (textFile.exists() && textFile.length() > 0L) {
                    content = TextPackContent(textFilePath = textFile.absolutePath, extractDir = stableDir)
                } else {
                    // 文件异常，重新解压
                    val zipBytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw Exception("无法读取文件")
                    content = TextPackExtractor.extract(zipBytes, stableDir)
                        ?: throw Exception("解压失败")
                }
            } else {
                // 首次打开或目录被清理，重新解压
                val zipBytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw Exception("无法读取文件")
                if (zipBytes.isEmpty()) throw Exception("文件为空")
                content = TextPackExtractor.extract(zipBytes, stableDir)
                    ?: throw Exception("解压失败或未找到 text.markdown")
            }

            // 确认正文文件有效
            val textFile = File(content.textFilePath)
            if (!textFile.exists() || textFile.length() == 0L) {
                TextPackExtractor.cleanup(content.extractDir)
                throw Exception("解压后文件未找到")
            }

            activeTextPackDir = content.extractDir

            startActivity(ReaderActivity.intent(this, uri.toString(), content.textFilePath))

            saveToHistory(uri, fileName, stableDir.absolutePath)
        } catch (e: Exception) {
            Toast.makeText(this, "无法打开 .textpack：${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    // ─────────────── 普通 .md 文件处理 ───────────────

    private fun openMdFile(uri: Uri, fileName: String) {
        takePersistUriPermission(uri)
        // 将文件复制到内部缓存，确保重启后仍可访问（外部 content:// URI 在部分国产 ROM 上不会持久化）
        val cachedFile = copyToCache(uri, fileName)
        val fileUri = Uri.fromFile(cachedFile)
        startActivity(ReaderActivity.intent(this, fileUri.toString()))
        saveToHistory(fileUri, fileName)
    }

    /**
     * 将 content:// URI 的文件内容复制到内部缓存目录。
     *
     * 重名规则（2026-10-29 修）：
     *  1. 同名且**内容相同** → 复用已有文件（重复打开同一文件不再堆出 文件名_1/_2 副本、不再多出历史）；
     *  2. 同名但**内容不同** → 落到 文件名_1.md / 文件名_2.md …，两个同名不同文件都保留、各自一条历史；
     *  3. 已存在但 0 字节（上次复制中断）→ 直接覆盖。
     * 判定用长度 + MD5，避免把"同名不同文件"误认为同一个。
     */
    private fun copyToCache(uri: Uri, fileName: String): File {
        val cacheDir = File(cacheDir, "md_cache")
        cacheDir.mkdirs()
        val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw Exception("无法读取文件")
        if (bytes.isEmpty()) throw Exception("文件为空")
        val digest = md5Of(bytes)

        val baseName = fileName.substringBeforeLast(".").ifEmpty { fileName }
        val ext = fileName.substringAfterLast(".", "")
            .let { if (it.isEmpty() || it == fileName) "" else ".$it" }

        var index = 0
        while (index < 100) {
            val candidate = if (index == 0) File(cacheDir, "$baseName$ext")
                            else File(cacheDir, "${baseName}_$index$ext")
            if (!candidate.exists() || candidate.length() == 0L) {
                candidate.outputStream().use { it.write(bytes) }
                return candidate
            }
            if (candidate.length() == bytes.size.toLong() &&
                md5Of(candidate.readBytes()) == digest
            ) {
                return candidate          // 同名同内容 → 复用
            }
            index++
        }
        throw Exception("同名文件过多")
    }

    private fun md5Of(bytes: ByteArray): String {
        val d = java.security.MessageDigest.getInstance("MD5").digest(bytes)
        val hex = "0123456789abcdef"
        return buildString(d.size * 2) {
            for (b in d) {
                val v = b.toInt() and 0xFF
                append(hex[v ushr 4])
                append(hex[v and 0x0F])
            }
        }
    }

    // ─────────────── 历史记录打开 ───────────────

    private fun openFileFromHistory(entry: HistoryItem) {
        val uri = Uri.parse(entry.filePath)
        val fileName = entry.fileName

        try {
            val isTextPack = fileName.endsWith(".textpack", ignoreCase = true)

            // ── 普通 .md ──
            // 历史里的 file:// 就是我们自己的缓存副本，直接打开即可。**绝不能再走 copyToCache**：
            // 原实现调 openMdFile() 会再复制一次（重名 → 文件名_1.md）并按新路径存历史，
            // 导致每打开一次就多一条重复记录（2026-10-29 实机恶性 bug）。
            if (!isTextPack) {
                val localUri = if (uri.scheme == "file") {
                    val file = File(uri.path ?: "")
                    if (!file.exists()) throw Exception("文件已不存在")
                    uri
                } else {
                    // content:// 老记录：复制一次到缓存，并把这条记录原地迁移成 file://（不留两行）
                    takePersistUriPermission(uri)
                    contentResolver.openInputStream(uri)?.use { it.close() }
                        ?: throw SecurityException("文件已不存在")
                    val newUri = Uri.fromFile(copyToCache(uri, fileName))
                    historyManager.delete(entry)
                    newUri
                }
                startActivity(ReaderActivity.intent(this, localUri.toString()))
                saveToHistory(localUri, fileName, entry.extractDirPath)
                return
            }

            // ── .textpack：保持原有"解压/复用"逻辑 ──
            if (uri.scheme != "file") {
                takePersistUriPermission(uri)
                contentResolver.openInputStream(uri)?.use { it.close() }
                    ?: throw SecurityException("文件已不存在")
            }
            val stableDir = TextPackExtractor.getStableExtractDir(this, uri.toString())
            if (TextPackExtractor.isExtracted(stableDir)) {
                // 已解压过，直接复用
                val textFile = File(stableDir, "text.markdown")
                if (textFile.exists() && textFile.length() > 0L) {
                    startActivity(
                        ReaderActivity.intent(this, uri.toString(), textFile.absolutePath)
                    )
                    saveToHistory(uri, fileName, stableDir.absolutePath)
                    return
                }
            }
            // 需要重新解压
            val zipBytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw Exception("无法读取文件")
            if (zipBytes.isEmpty()) throw Exception("文件为空")
            val content = TextPackExtractor.extract(zipBytes, stableDir)
                ?: throw Exception("解压失败")
            val textFile = File(content.textFilePath)
            if (!textFile.exists() || textFile.length() == 0L) {
                TextPackExtractor.cleanup(content.extractDir)
                throw Exception("解压后文件未找到")
            }
            activeTextPackDir = content.extractDir

            startActivity(
                ReaderActivity.intent(this, uri.toString(), content.textFilePath)
            )
            saveToHistory(uri, fileName, stableDir.absolutePath)
        } catch (e: Exception) {
            showFileDeletedDialog(entry)
        }
    }

    // ─────────────── 辅助方法 ───────────────

    private fun takePersistUriPermission(uri: Uri) {
        try {
            contentResolver.takePersistableUriPermission(
                uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) {}
    }

    private fun showFileDeletedDialog(entry: HistoryItem) {
        AlertDialog.Builder(this)
            .setTitle(R.string.file_deleted_title)
            .setMessage(R.string.file_deleted_message)
            .setPositiveButton(R.string.delete_entry) { _, _ ->
                if (entry.extractDirPath.isNotEmpty()) {
                    TextPackExtractor.cleanup(File(entry.extractDirPath))
                }
                historyManager.delete(entry)
                loadHistory()
            }
            .setNegativeButton(R.string.keep_entry) { _, _ ->
                historyManager.markUnavailable(entry)
                loadHistory()
            }
            .setCancelable(false)
            .show()
    }

    private fun saveToHistory(uri: Uri, fileName: String, extractDirPath: String = "") {
        val existing = historyManager.getHistoryByPath(uri.toString())
        if (existing != null) {
            historyManager.insertOrUpdate(existing.copy(
                lastReadTime = System.currentTimeMillis(),
                isAvailable = true,
                fileName = fileName,
                extractDirPath = extractDirPath
            ))
        } else {
            historyManager.insertOrUpdate(HistoryItem(
                filePath = uri.toString(),
                fileName = fileName,
                extractDirPath = extractDirPath
            ))
        }
    }

    private fun getFileName(uri: Uri): String {
        return try {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && nameIndex >= 0) cursor.getString(nameIndex)
                else uri.lastPathSegment
            } ?: uri.lastPathSegment ?: "未知文件"
        } catch (e: Exception) {
            uri.lastPathSegment ?: "未知文件"
        }
    }

    /** 清理上次打开的 .textpack 解压缓存 */
    private fun cleanupTextPackCache() {
        activeTextPackDir?.let {
            TextPackExtractor.cleanup(it)
            activeTextPackDir = null
        }
    }
}
