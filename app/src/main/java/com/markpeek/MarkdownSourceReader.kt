package com.markpeek

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Markdown 正文读取。
 *
 * 统一处理两件事：
 *  1. 编码 —— 先看 BOM，再按严格 UTF-8 解码；失败则按 Windows 中文编辑器常见的 GB18030 兜底，
 *     避免中文内容变乱码、BOM 混进首个标题。
 *  2. 体积 —— 两条读取路径共用 10MB 上限（textpack 解压正文以前没有限制）。
 *
 * 另外剥掉文档开头的 YAML front matter，否则它会作为正文渲染成一串分隔线和标题。
 */
object MarkdownSourceReader {

    private const val MAX_BYTES = 10 * 1024 * 1024

    /** front matter 只可能出现在文档最开头，且不会太长；超过这些限制就不认为是 front matter。 */
    private const val MAX_FRONT_MATTER_CHARS = 2000
    private const val MAX_FRONT_MATTER_LINES = 30

    /**
     * @param textFilePath .textpack 解压后的正文路径；非空时优先按本地文件读取
     * @param fileUri      普通 .md 的 file:// 或 content:// 地址
     */
    fun read(context: Context, fileUri: String, textFilePath: String): String {
        val bytes = if (textFilePath.isNotEmpty()) {
            readLocalFile(File(textFilePath))
        } else {
            readUri(context, Uri.parse(fileUri))
        }
        return stripFrontMatter(decode(bytes))
    }

    private fun readLocalFile(file: File): ByteArray {
        if (!file.exists()) {
            throw MarkdownReadException("文件不存在：${file.absolutePath}（可能缓存已被系统清理）")
        }
        if (file.length() == 0L) {
            throw MarkdownReadException("文件为空：${file.name}")
        }
        if (file.length() > MAX_BYTES) {
            throw MarkdownReadException(tooLargeMessage(file.length()))
        }
        return file.readBytes()
    }

    private fun readUri(context: Context, uri: Uri): ByteArray {
        val declaredSize = querySize(context, uri)
        if (declaredSize > MAX_BYTES) {
            throw MarkdownReadException(tooLargeMessage(declaredSize))
        }
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw MarkdownReadException("无法读取文件：$uri")
        stream.use { return readAll(it) }
    }

    private fun readAll(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            if (read == 0) continue
            total += read
            if (total > MAX_BYTES) throw MarkdownReadException(tooLargeMessage(total.toLong()))
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun querySize(context: Context, uri: Uri): Long = try {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst() && index >= 0) cursor.getLong(index) else -1L
        } ?: -1L
    } catch (_: Exception) {
        -1L
    }

    private fun decode(bytes: ByteArray): String {
        // 1. BOM 优先
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }

        // 2. 严格 UTF-8（能识别出非法字节序列，而不是静默替换成 U+FFFD）
        return try {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            // 3. 中文 Windows 上常见的 GB18030
            runCatching { String(bytes, Charset.forName("GB18030")) }
                .getOrElse { String(bytes, Charsets.UTF_8) }
        }
    }

    /**
     * 剥掉开头的 YAML front matter（`--- ... ---`）。
     * 只有当开头是 `---`、能在限定行数内找到结束标记、且中间确实含 `key:` 形式的内容时才剥离，
     * 避免把正文里的分隔线误当成 front matter 删掉。
     */
    private fun stripFrontMatter(source: String): String {
        val match = FRONT_MATTER.find(source) ?: return source
        val body = match.groupValues[1]
        if (body.length > MAX_FRONT_MATTER_CHARS) return source

        val lines = body.lines()
        if (lines.size > MAX_FRONT_MATTER_LINES) return source
        val meaningful = lines.filter { it.isNotBlank() }
        if (meaningful.isEmpty() || meaningful.none { YAML_KEY.containsMatchIn(it) }) return source

        return source.substring(match.range.last + 1)
    }

    private fun tooLargeMessage(size: Long): String =
        "文件过大（${size / 1_048_576}MB），MarkPeek 不支持打开超过 10MB 的文件"

    /** 文档开头的 front matter 块，捕获组是 `---` 之间的内容 */
    private val FRONT_MATTER = Regex("\\A---[ \\t]*\\r?\\n([\\s\\S]*?)\\r?\\n(?:---|\\.\\.\\.)[ \\t]*(?:\\r?\\n|\\z)")

    /** 形如 `title: xxx` / `tags: [a, b]` 的 YAML 键 */
    private val YAML_KEY = Regex("^[A-Za-z0-9_.\\-]+\\s*:")
}

/** 读取阶段的失败（文件缺失/过大/编码等），message 直接面向用户展示 */
class MarkdownReadException(message: String) : Exception(message)
