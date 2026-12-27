package com.blinkcatch.app.utils

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class HistoryStatus { ACTIVE, DONE, FAILED, CANCELLED }

/** One download the user started: what link they pasted, what it became, and where it was saved. */
data class HistoryEntry(
    val id: String,
    val sourceUrl: String,
    val title: String,
    val platform: String,
    val formatSpec: String,
    val isAudio: Boolean,
    val status: HistoryStatus,
    val filePaths: List<String> = emptyList(),
    val error: String? = null,
    val createdAt: Long = System.currentTimeMillis()
) {
    val isPhoto: Boolean get() = formatSpec == "photo"
}

/**
 * Persistent download history (newest first), stored as a small JSON file in app storage.
 */
object DownloadHistory {

    private const val FILE_NAME = "download_history.json"
    private const val MAX_ENTRIES = 300

    private val _entries = MutableStateFlow<List<HistoryEntry>>(emptyList())
    val entries: StateFlow<List<HistoryEntry>> = _entries.asStateFlow()

    private var file: File? = null
    private val lock = Any()

    fun init(context: Context) = synchronized(lock) {
        if (file != null) return
        val target = File(context.applicationContext.filesDir, FILE_NAME)
        file = target
        val loaded = runCatching { parse(target.readText()) }.getOrDefault(emptyList())
        // Jobs that were running when the app was killed can't finish any more.
        _entries.value = loaded.map {
            if (it.status == HistoryStatus.ACTIVE) it.copy(status = HistoryStatus.FAILED, error = "Interrupted. Tap retry to try again.") else it
        }
        if (loaded.any { it.status == HistoryStatus.ACTIVE }) persist()
    }

    fun get(id: String): HistoryEntry? = _entries.value.firstOrNull { it.id == id }

    fun add(entry: HistoryEntry) = synchronized(lock) {
        _entries.value = (listOf(entry) + _entries.value.filterNot { it.id == entry.id }).take(MAX_ENTRIES)
        persist()
    }

    fun update(id: String, transform: (HistoryEntry) -> HistoryEntry) = synchronized(lock) {
        var changed = false
        _entries.value = _entries.value.map {
            if (it.id == id) {
                changed = true
                transform(it)
            } else {
                it
            }
        }
        if (changed) persist()
    }

    fun remove(id: String) = synchronized(lock) {
        _entries.value = _entries.value.filterNot { it.id == id }
        persist()
    }

    /** Clears finished entries; running downloads stay. */
    fun clearFinished() = synchronized(lock) {
        _entries.value = _entries.value.filter { it.status == HistoryStatus.ACTIVE }
        persist()
    }

    private fun persist() {
        val target = file ?: return
        val array = JSONArray()
        _entries.value.forEach { e ->
            array.put(
                JSONObject()
                    .put("id", e.id)
                    .put("url", e.sourceUrl)
                    .put("title", e.title)
                    .put("platform", e.platform)
                    .put("format", e.formatSpec)
                    .put("audio", e.isAudio)
                    .put("status", e.status.name)
                    .put("files", JSONArray(e.filePaths))
                    .put("error", e.error ?: JSONObject.NULL)
                    .put("createdAt", e.createdAt)
            )
        }
        runCatching {
            val tmp = File(target.parentFile, "$FILE_NAME.tmp")
            tmp.writeText(array.toString())
            if (!tmp.renameTo(target)) {
                target.writeText(array.toString())
                tmp.delete()
            }
        }
    }

    private fun parse(text: String): List<HistoryEntry> {
        val array = JSONArray(text)
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val files = o.optJSONArray("files")
            HistoryEntry(
                id = o.optString("id").ifBlank { return@mapNotNull null },
                sourceUrl = o.optString("url"),
                title = o.optString("title", "Media"),
                platform = o.optString("platform", "Web Video"),
                formatSpec = o.optString("format", "best"),
                isAudio = o.optBoolean("audio"),
                status = runCatching { HistoryStatus.valueOf(o.optString("status")) }.getOrDefault(HistoryStatus.FAILED),
                filePaths = files?.let { arr -> (0 until arr.length()).map { arr.optString(it) } }.orEmpty(),
                error = if (o.isNull("error")) null else o.optString("error"),
                createdAt = o.optLong("createdAt", System.currentTimeMillis())
            )
        }
    }
}
