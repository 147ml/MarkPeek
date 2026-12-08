package com.markpeek

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * 历史记录管理器 - 使用 SharedPreferences 替代 Room
 */
class HistoryManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getAllHistory(): List<HistoryItem> {
        val json = prefs.getString(KEY_HISTORY, "[]") ?: "[]"
        val list = mutableListOf<HistoryItem>()
        try {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(HistoryItem(
                    id = obj.getInt("id"),
                    filePath = obj.getString("filePath"),
                    fileName = obj.getString("fileName"),
                    readPosition = obj.optInt("readPosition", 0),
                    lastReadTime = obj.getLong("lastReadTime"),
                    isAvailable = obj.optBoolean("isAvailable", true),
                    extractDirPath = obj.optString("extractDirPath", "")
                ))
            }
        } catch (_: Exception) {}
        return list.sortedByDescending { it.lastReadTime }
    }

    fun getHistoryByPath(path: String): HistoryItem? {
        return getAllHistory().find { it.filePath == path }
    }

    fun insertOrUpdate(entry: HistoryItem) {
        val list = getAllHistory().toMutableList()
        val existing = list.indexOfFirst { it.filePath == entry.filePath }
        if (existing >= 0) {
            list[existing] = entry.copy(id = list[existing].id)
        } else {
            val maxId = list.maxOfOrNull { it.id } ?: 0
            list.add(entry.copy(id = maxId + 1))
        }
        saveList(list)
    }

    fun markUnavailable(entry: HistoryItem) {
        val list = getAllHistory().toMutableList()
        val index = list.indexOfFirst { it.id == entry.id }
        if (index >= 0) {
            list[index] = list[index].copy(isAvailable = false)
            saveList(list)
        }
    }

    fun delete(entry: HistoryItem) {
        val list = getAllHistory().toMutableList()
        list.removeAll { it.id == entry.id }
        saveList(list)
    }

    private fun saveList(list: List<HistoryItem>) {
        val arr = JSONArray()
        for (item in list) {
            val obj = JSONObject()
            obj.put("id", item.id)
            obj.put("filePath", item.filePath)
            obj.put("fileName", item.fileName)
            obj.put("readPosition", item.readPosition)
            obj.put("lastReadTime", item.lastReadTime)
            obj.put("isAvailable", item.isAvailable)
            obj.put("extractDirPath", item.extractDirPath)
            arr.put(obj)
        }
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "md_reader_prefs"
        private const val KEY_HISTORY = "history"
    }
}

/**
 * 历史记录数据类（替代 Room Entity）
 */
data class HistoryItem(
    val id: Int = 0,
    val filePath: String,
    val fileName: String,
    val readPosition: Int = 0,
    val lastReadTime: Long = System.currentTimeMillis(),
    val isAvailable: Boolean = true,
    /** .textpack 的解压目录路径，用于清理持久文件 */
    val extractDirPath: String = ""
)
