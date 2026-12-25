package com.hakim.keylans

import android.content.Context
import org.json.JSONArray

class ClipboardHistoryHelper(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveText(rawText: String?) {
        val text = rawText?.trim().orEmpty()
        if (text.isEmpty()) return

        val items = getItems().toMutableList()
        items.remove(text)
        items.add(0, text)
        while (items.size > MAX_ITEMS) {
            items.removeAt(items.lastIndex)
        }
        persist(items)
    }

    fun getItems(): List<String> {
        val json = prefs.getString(KEY_ITEMS, null) ?: return emptyList()
        return try {
            val array = JSONArray(json)
            buildList {
                for (i in 0 until array.length()) {
                    val value = array.optString(i, "")
                    if (value.isNotEmpty()) {
                        add(value)
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun clear() {
        prefs.edit().remove(KEY_ITEMS).apply()
    }

    private fun persist(items: List<String>) {
        val array = JSONArray()
        for (item in items) {
            array.put(item)
        }
        prefs.edit().putString(KEY_ITEMS, array.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "keylans_clipboard_prefs"
        private const val KEY_ITEMS = "items"
        private const val MAX_ITEMS = 10
    }
}
