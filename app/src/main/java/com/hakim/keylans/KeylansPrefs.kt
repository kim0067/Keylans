package com.hakim.keylans

import android.content.Context

enum class KeyboardSize(
    val keyId: String,
    val label: String,
    val rowHeightDp: Int,
    val keyTextSp: Float,
    val numberRowHeightDp: Int,
    val numberTextSp: Float,
    val choiceHeightDp: Int
) {
    SMALL("small", "Kecil", 46, 20f, 38, 17f, 144),
    MEDIUM("medium", "Sedang", 54, 23f, 44, 19f, 168),
    LARGE("large", "Besar", 62, 26f, 48, 21f, 188),
    XLARGE("xlarge", "Sangat Besar", 70, 28f, 52, 22f, 206);

    companion object {
        fun fromId(id: String?): KeyboardSize {
            return entries.firstOrNull { it.keyId == id } ?: MEDIUM
        }
    }
}

class KeylansPrefs(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var showNumberRow: Boolean
        get() = prefs.getBoolean(KEY_SHOW_NUMBER_ROW, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_NUMBER_ROW, value).apply()

    var longPressPunctuation: Boolean
        get() = prefs.getBoolean(KEY_LONG_PRESS_PUNCTUATION, true)
        set(value) = prefs.edit().putBoolean(KEY_LONG_PRESS_PUNCTUATION, value).apply()

    var showOptionalSymbols: Boolean
        get() = prefs.getBoolean(KEY_SHOW_OPTIONAL_SYMBOLS, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_OPTIONAL_SYMBOLS, value).apply()

    var hapticFeedback: Boolean
        get() = prefs.getBoolean(KEY_HAPTIC_FEEDBACK, true)
        set(value) = prefs.edit().putBoolean(KEY_HAPTIC_FEEDBACK, value).apply()

    var cleanSpeech: Boolean
        get() = prefs.getBoolean(KEY_CLEAN_SPEECH, true)
        set(value) = prefs.edit().putBoolean(KEY_CLEAN_SPEECH, value).apply()

    var keyboardSize: KeyboardSize
        get() = KeyboardSize.fromId(prefs.getString(KEY_KEYBOARD_SIZE, KeyboardSize.MEDIUM.keyId))
        set(value) = prefs.edit().putString(KEY_KEYBOARD_SIZE, value.keyId).apply()

    companion object {
        private const val PREFS_NAME = "keylans_settings_prefs"
        private const val KEY_SHOW_NUMBER_ROW = "show_number_row"
        private const val KEY_LONG_PRESS_PUNCTUATION = "long_press_punctuation"
        private const val KEY_SHOW_OPTIONAL_SYMBOLS = "show_optional_symbols"
        private const val KEY_HAPTIC_FEEDBACK = "haptic_feedback"
        private const val KEY_CLEAN_SPEECH = "clean_speech"
        private const val KEY_KEYBOARD_SIZE = "keyboard_size"
    }
}
