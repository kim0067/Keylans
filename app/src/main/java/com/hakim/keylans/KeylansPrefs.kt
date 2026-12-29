package com.hakim.keylans

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable

enum class AppThemeMode(val keyId: String, val label: String) {
    LIGHT("light", "Terang"),
    DARK("dark", "Gelap"),
    SYSTEM("system", "Ikuti Sistem");

    companion object {
        fun fromId(id: String?): AppThemeMode {
            return entries.firstOrNull { it.keyId == id } ?: LIGHT
        }
    }
}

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

data class KeylansPalette(
    val isDark: Boolean,
    val keyboardBg: Int,
    val topBarBg: Int,
    val topBarPressed: Int,
    val keyBg: Int,
    val keyPressed: Int,
    val keyBorder: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val modeKeyBg: Int,
    val modeKeyPressed: Int,
    val modeKeyBorder: Int,
    val actionBg: Int,
    val actionPressed: Int,
    val actionBorder: Int,
    val voiceBg: Int,
    val voicePressed: Int,
    val voiceBorder: Int,
    val deleteBg: Int,
    val deletePressed: Int,
    val deleteBorder: Int,
    val deleteTint: Int,
    val capsBg: Int,
    val capsPressed: Int,
    val capsBorder: Int,
    val popupBg: Int,
    val popupBorder: Int,
    val popupHighlightBg: Int,
    val previewCardBg: Int,
    val noticeBg: Int,
    val noticeText: Int
) {
    fun makeButtonDrawable(
        normal: Int,
        pressed: Int,
        border: Int,
        radiusPx: Float,
        strokePx: Int = 2
    ): StateListDrawable {
        val pressedShape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(pressed)
            cornerRadius = radiusPx
            if (strokePx > 0) setStroke(strokePx, border)
        }
        val normalShape = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(normal)
            cornerRadius = radiusPx
            if (strokePx > 0) setStroke(strokePx, border)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressedShape)
            addState(intArrayOf(), normalShape)
        }
    }

    fun makeCardDrawable(fill: Int, border: Int, radiusPx: Float, strokePx: Int = 2): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(fill)
            cornerRadius = radiusPx
            if (strokePx > 0) setStroke(strokePx, border)
        }
    }

    companion object {
        fun resolve(context: Context, mode: AppThemeMode): KeylansPalette {
            val useDark = when (mode) {
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
                AppThemeMode.SYSTEM -> {
                    val nightFlags = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                    nightFlags == Configuration.UI_MODE_NIGHT_YES
                }
            }
            return if (useDark) DARK else LIGHT
        }

        val LIGHT = KeylansPalette(
            isDark = false,
            keyboardBg = Color.parseColor("#DCE3EC"),
            topBarBg = Color.parseColor("#1E293B"),
            topBarPressed = Color.parseColor("#475569"),
            keyBg = Color.parseColor("#FFFFFF"),
            keyPressed = Color.parseColor("#CBD5E1"),
            keyBorder = Color.parseColor("#94A3B8"),
            textPrimary = Color.parseColor("#0F172A"),
            textSecondary = Color.parseColor("#334155"),
            modeKeyBg = Color.parseColor("#334155"),
            modeKeyPressed = Color.parseColor("#1E293B"),
            modeKeyBorder = Color.parseColor("#1E293B"),
            actionBg = Color.parseColor("#1D4ED8"),
            actionPressed = Color.parseColor("#1E3A8A"),
            actionBorder = Color.parseColor("#1E40AF"),
            voiceBg = Color.parseColor("#047857"),
            voicePressed = Color.parseColor("#064E3B"),
            voiceBorder = Color.parseColor("#065F46"),
            deleteBg = Color.parseColor("#FEE2E2"),
            deletePressed = Color.parseColor("#FECACA"),
            deleteBorder = Color.parseColor("#DC2626"),
            deleteTint = Color.parseColor("#991B1B"),
            capsBg = Color.parseColor("#B45309"),
            capsPressed = Color.parseColor("#92400E"),
            capsBorder = Color.parseColor("#78350F"),
            popupBg = Color.parseColor("#1E293B"),
            popupBorder = Color.parseColor("#FFFFFF"),
            popupHighlightBg = Color.parseColor("#2563EB"),
            previewCardBg = Color.parseColor("#FFFFFF"),
            noticeBg = Color.parseColor("#FEF3C7"),
            noticeText = Color.parseColor("#92400E")
        )

        val DARK = KeylansPalette(
            isDark = true,
            keyboardBg = Color.parseColor("#0F172A"),
            topBarBg = Color.parseColor("#020617"),
            topBarPressed = Color.parseColor("#334155"),
            keyBg = Color.parseColor("#1E293B"),
            keyPressed = Color.parseColor("#334155"),
            keyBorder = Color.parseColor("#475569"),
            textPrimary = Color.parseColor("#F8FAFC"),
            textSecondary = Color.parseColor("#CBD5E1"),
            modeKeyBg = Color.parseColor("#334155"),
            modeKeyPressed = Color.parseColor("#475569"),
            modeKeyBorder = Color.parseColor("#64748B"),
            actionBg = Color.parseColor("#2563EB"),
            actionPressed = Color.parseColor("#1D4ED8"),
            actionBorder = Color.parseColor("#60A5FA"),
            voiceBg = Color.parseColor("#059669"),
            voicePressed = Color.parseColor("#047857"),
            voiceBorder = Color.parseColor("#34D399"),
            deleteBg = Color.parseColor("#450A0A"),
            deletePressed = Color.parseColor("#7F1D1D"),
            deleteBorder = Color.parseColor("#EF4444"),
            deleteTint = Color.parseColor("#FCA5A5"),
            capsBg = Color.parseColor("#D97706"),
            capsPressed = Color.parseColor("#B45309"),
            capsBorder = Color.parseColor("#FCD34D"),
            popupBg = Color.parseColor("#020617"),
            popupBorder = Color.parseColor("#93C5FD"),
            popupHighlightBg = Color.parseColor("#2563EB"),
            previewCardBg = Color.parseColor("#1E293B"),
            noticeBg = Color.parseColor("#451A03"),
            noticeText = Color.parseColor("#FDE68A")
        )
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

    var showLongPressPreview: Boolean
        get() = prefs.getBoolean(KEY_SHOW_LONG_PRESS_PREVIEW, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_LONG_PRESS_PREVIEW, value).apply()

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

    var themeMode: AppThemeMode
        get() = AppThemeMode.fromId(prefs.getString(KEY_THEME_MODE, AppThemeMode.LIGHT.keyId))
        set(value) = prefs.edit().putString(KEY_THEME_MODE, value.keyId).apply()

    companion object {
        private const val PREFS_NAME = "keylans_settings_prefs"
        private const val KEY_SHOW_NUMBER_ROW = "show_number_row"
        private const val KEY_LONG_PRESS_PUNCTUATION = "long_press_punctuation"
        private const val KEY_SHOW_LONG_PRESS_PREVIEW = "show_long_press_preview"
        private const val KEY_SHOW_OPTIONAL_SYMBOLS = "show_optional_symbols"
        private const val KEY_HAPTIC_FEEDBACK = "haptic_feedback"
        private const val KEY_CLEAN_SPEECH = "clean_speech"
        private const val KEY_KEYBOARD_SIZE = "keyboard_size"
        private const val KEY_THEME_MODE = "theme_mode"
    }
}
