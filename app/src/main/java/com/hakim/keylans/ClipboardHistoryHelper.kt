package com.hakim.keylans

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class ClipboardItem(
    val text: String,
    val pinned: Boolean
)

enum class PinResult {
    PINNED,
    UNPINNED,
    LIMIT_REACHED
}

class ClipboardHistoryHelper(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveText(rawText: String?) {
        val text = rawText?.trim().orEmpty()
        if (text.isEmpty()) return

        val items = getItems().toMutableList()
        val existing = items.firstOrNull { it.text == text }
        if (existing != null) {
            // Jika sudah ada, pindahkan ke urutan teratas dalam kelompoknya (pinned tetap pinned)
            items.remove(existing)
            items.add(0, existing)
        } else {
            items.add(0, ClipboardItem(text = text, pinned = false))
        }

        val pinned = items.filter { it.pinned }.take(MAX_PINNED_ITEMS)
        val unpinned = items.filter { !it.pinned }.take(MAX_UNPINNED_ITEMS)
        persist(pinned + unpinned)
    }

    fun getItems(): List<ClipboardItem> {
        val json = prefs.getString(KEY_ITEMS, null) ?: return emptyList()
        return try {
            val array = JSONArray(json)
            val parsed = ArrayList<ClipboardItem>(array.length())
            for (i in 0 until array.length()) {
                val entry = array.opt(i)
                when (entry) {
                    is JSONObject -> {
                        val value = entry.optString("text", "")
                        val pinned = entry.optBoolean("pinned", false)
                        if (value.isNotEmpty()) {
                            parsed.add(ClipboardItem(text = value, pinned = pinned))
                        }
                    }
                    is String -> {
                        // Kompatibilitas dengan format lama (array string biasa)
                        if (entry.isNotEmpty()) {
                            parsed.add(ClipboardItem(text = entry, pinned = false))
                        }
                    }
                }
            }
            val pinned = parsed.filter { it.pinned }
            val unpinned = parsed.filter { !it.pinned }
            pinned + unpinned
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun togglePin(text: String): PinResult {
        val items = getItems().toMutableList()
        val index = items.indexOfFirst { it.text == text }
        if (index == -1) return PinResult.UNPINNED

        val item = items[index]
        if (item.pinned) {
            items[index] = item.copy(pinned = false)
            persistSorted(items)
            return PinResult.UNPINNED
        }

        val pinnedCount = items.count { it.pinned }
        if (pinnedCount >= MAX_PINNED_ITEMS) {
            return PinResult.LIMIT_REACHED
        }

        items.removeAt(index)
        items.add(0, item.copy(pinned = true))
        persistSorted(items)
        return PinResult.PINNED
    }

    fun deleteTexts(textsToDelete: Set<String>) {
        if (textsToDelete.isEmpty()) return
        val remaining = getItems().filter { it.text !in textsToDelete }
        persistSorted(remaining)
    }

    fun clearUnpinned() {
        val pinnedOnly = getItems().filter { it.pinned }
        persistSorted(pinnedOnly)
    }

    private fun persistSorted(items: List<ClipboardItem>) {
        val pinned = items.filter { it.pinned }.take(MAX_PINNED_ITEMS)
        val unpinned = items.filter { !it.pinned }.take(MAX_UNPINNED_ITEMS)
        persist(pinned + unpinned)
    }

    private fun persist(items: List<ClipboardItem>) {
        val array = JSONArray()
        for (item in items) {
            val obj = JSONObject()
                .put("text", item.text)
                .put("pinned", item.pinned)
            array.put(obj)
        }
        prefs.edit().putString(KEY_ITEMS, array.toString()).apply()
    }

    companion object {
        const val MAX_PINNED_ITEMS = 10
        private const val MAX_UNPINNED_ITEMS = 15
        private const val PREFS_NAME = "keylans_clipboard_prefs"
        private const val KEY_ITEMS = "items"
    }
}
