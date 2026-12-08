package com.markpeek

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * TextPack 解压器 — 将 .textpack 文件（TextBundle 压缩格式）解压到持久目录。
 *
 * 解压目录使用 URI 的 MD5 哈希作为目录名，确保：
 *  - 同一文件每次都解压到同一目录（避免重复解压）
 *  - 目录放在 filesDir/textpacks/ 下（系统不会自动清理）
 *  - 只有用户从历史记录中删除时才清理
 */
object TextPackExtractor {

    private const val BASE_DIR = "textpacks"

    /**
     * 根据 URI 生成稳定的解压目录路径（不依赖随机 ID）
     */
    fun getStableExtractDir(context: Context, uriString: String): File {
        val hash = MessageDigest.getInstance("MD5")
            .digest(uriString.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(context.filesDir, "$BASE_DIR/$hash")
    }

    /**
     * 检查解压目录是否有效（目录存在且包含 text.markdown）
     */
    fun isExtracted(extractDir: File): Boolean {
        if (!extractDir.isDirectory) return false
        val textFile = File(extractDir, "text.markdown")
        return textFile.exists() && textFile.length() > 0L
    }

    /**
     * 解压 .textpack 到指定目录
     */
    fun extract(zipBytes: ByteArray, extractDir: File): TextPackContent? {
        if (zipBytes.isEmpty()) return null

        extractDir.mkdirs()
        if (!extractDir.isDirectory) return null

        return try {
            ZipInputStream(zipBytes.inputStream()).use { zis ->
                var entry = zis.nextEntry
                var textFilePath: String? = null

                while (entry != null) {
                    val outFile = File(extractDir, entry.name)

                    // Zip Slip 安全校验
                    if (!outFile.canonicalPath.startsWith(extractDir.canonicalPath + File.separator)) {
                        entry = zis.nextEntry
                        continue
                    }

                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos ->
                            zis.copyTo(fos)
                        }

                        // 识别正文文件（text.markdown 或 text.md）
                        val lowerName = entry.name.lowercase()
                        if (textFilePath == null && (
                                lowerName == "text.markdown" || lowerName == "text.md" ||
                                lowerName.endsWith("/text.markdown") || lowerName.endsWith("/text.md"))) {
                            if (outFile.exists() && outFile.length() > 0) {
                                textFilePath = outFile.absolutePath
                            }
                        }
                    }
                    entry = zis.nextEntry
                }

                if (textFilePath != null) {
                    TextPackContent(textFilePath = textFilePath, extractDir = extractDir)
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            extractDir.deleteRecursively()
            null
        }
    }

    fun cleanup(extractDir: File) {
        try { extractDir.deleteRecursively() } catch (_: Exception) {}
    }
}

data class TextPackContent(
    val textFilePath: String,
    val extractDir: File
)
