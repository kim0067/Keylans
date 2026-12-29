package com.hakim.keylans

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat

class KeylansIME : InputMethodService() {

    private enum class KeyboardMode {
        CHOICE,
        QWERTY,
        SYMBOLS,
        EMOJI,
        TEXT_EDIT,
        VOICE,
        CLIPBOARD
    }

    private enum class ShiftState {
        LOWER,
        SINGLE_UPPER,
        CAPS_LOCK
    }

    private enum class EmojiCategory {
        FACES,
        HANDS,
        HEARTS,
        SYMBOLS
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var clipboardManager: ClipboardManager
    private lateinit var clipboardHistory: ClipboardHistoryHelper
    private lateinit var prefs: KeylansPrefs
    private val undoHelper = TextUndoHelper()

    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener {
        captureCurrentClipboard()
    }

    // Panels
    private var panelModeChoice: View? = null
    private var panelQwerty: View? = null
    private var panelSymbols: View? = null
    private var panelEmoji: View? = null
    private var panelTextEdit: View? = null
    private var panelVoice: View? = null
    private var panelClipboard: View? = null

    // Top bar Undo/Redo for alpha feedback
    private var btnTopUndo: View? = null
    private var btnTopRedo: View? = null

    // Mode choice buttons (for dynamic height)
    private var btnModeType: View? = null
    private var btnModeVoice: View? = null

    // QWERTY rows & keys
    private var rowNumbers: View? = null
    private var rowLetters1: View? = null
    private var rowLetters2: View? = null
    private var rowLetters3: View? = null
    private var rowBottomQwerty: View? = null
    private var rowSymbolsNumbers: View? = null
    private var qwertyNumberButtons: List<Button> = emptyList()
    private var symbolsNumberButtons: List<Button> = emptyList()
    private var letterButtons: List<Button> = emptyList()
    private var btnShift: Button? = null
    private var btnEnter: Button? = null
    private var btnSymbolsEnter: Button? = null
    private var btnComma: Button? = null
    private var btnPeriod: Button? = null

    // Symbols panel
    private var containerCommonSymbols: LinearLayout? = null
    private var sectionOptionalSymbols: View? = null
    private var containerOptionalSymbols: LinearLayout? = null

    // Emoji panel
    private var containerEmojiGrid: LinearLayout? = null
    private var tabEmojiFaces: Button? = null
    private var tabEmojiHands: Button? = null
    private var tabEmojiHearts: Button? = null
    private var tabEmojiSymbols: Button? = null

    // Text Edit panel
    private var btnEditSelectToggle: Button? = null

    // Voice controls
    private var tvVoiceStatus: TextView? = null
    private var tvVoiceBtnLabel: TextView? = null
    private var tvVoiceHint: TextView? = null
    private var btnVoiceToggle: View? = null
    private var ivVoiceIcon: ImageView? = null
    private var cardVoicePreview: View? = null
    private var tvVoicePreviewLabel: TextView? = null
    private var tvVoicePreviewText: TextView? = null
    private var tvVoicePreviewRaw: TextView? = null
    private var btnVoiceInsertRaw: Button? = null

    // Clipboard controls
    private var containerClipboardItems: LinearLayout? = null
    private var tvClipboardEmpty: TextView? = null
    private var scrollClipboard: ScrollView? = null
    private var tvClipboardNotice: TextView? = null
    private var btnClipboardSelectMode: Button? = null
    private var btnClearClipboard: Button? = null
    private var barClipboardConfirm: View? = null
    private var tvClipboardConfirmMsg: TextView? = null

    // State
    private var currentMode = KeyboardMode.CHOICE
    private var lastOverlayReturnMode = KeyboardMode.CHOICE
    private var shiftState = ShiftState.SINGLE_UPPER
    private var lastShiftTapTimeMs = 0L
    private var isListening = false
    private var isEditSelecting = false
    private var currentEmojiCategory = EmojiCategory.FACES
    private var currentImeAction = EditorInfo.IME_ACTION_NONE
    private var isMultiLineField = false
    private var speechRecognizer: SpeechRecognizer? = null
    private var variantPopup: PopupWindow? = null

    // Voice preview state
    private var pendingVoiceRaw = ""
    private var pendingVoiceClean = ""

    // Clipboard state
    private var isClipboardSelectMode = false
    private val selectedClipboardTexts = LinkedHashSet<String>()
    private var pendingClipboardConfirmAction: (() -> Unit)? = null

    // Repeat delete runnable
    private val deleteRepeatRunnable = object : Runnable {
        override fun run() {
            deleteOneCharacter()
            mainHandler.postDelayed(this, DELETE_REPEAT_INTERVAL_MS)
        }
    }

    // Repeat cursor navigation runnable
    private var activeCursorKeyCode = KeyEvent.KEYCODE_DPAD_LEFT
    private val cursorRepeatRunnable = object : Runnable {
        override fun run() {
            sendCursorKey(activeCursorKeyCode)
            mainHandler.postDelayed(this, CURSOR_REPEAT_INTERVAL_MS)
        }
    }

    private val allLetters = listOf(
        "q", "w", "e", "r", "t", "y", "u", "i", "o", "p",
        "a", "s", "d", "f", "g", "h", "j", "k", "l",
        "z", "x", "c", "v", "b", "n", "m"
    )

    private val letterLongPressMap = mapOf(
        "q" to "%", "w" to "^", "e" to "=", "r" to "€", "t" to "~",
        "y" to "¥", "u" to "_", "i" to "|", "o" to "{", "p" to "}",
        "a" to "@", "s" to "$", "d" to "#", "f" to "&", "g" to "(",
        "h" to ")", "j" to "-", "k" to "+", "l" to "£",
        "z" to "*", "x" to "\"", "c" to "'", "v" to ":", "b" to ";",
        "n" to "!", "m" to "?"
    )

    private val numberDigits = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")

    private val numberVariantsMap = mapOf(
        "0" to listOf("⁰", "₀", "°", "∅"),
        "1" to listOf("¹", "₁", "½", "⅓", "¼", "⅛"),
        "2" to listOf("²", "₂", "⅔", "⅖"),
        "3" to listOf("³", "₃", "¾", "⅗", "⅜"),
        "4" to listOf("⁴", "₄", "⅘"),
        "5" to listOf("⁵", "₅", "⅚", "⅝"),
        "6" to listOf("⁶", "₆"),
        "7" to listOf("⁷", "₇", "⅞"),
        "8" to listOf("⁸", "₈", "∞"),
        "9" to listOf("⁹", "₉")
    )

    private val commonSymbols = listOf(
        "," to "Koma",
        "." to "Titik",
        ":" to "Titik dua",
        "?" to "Tanya",
        "(" to "Buka",
        ")" to "Tutup",
        "!" to "Seru",
        "/" to "Miring"
    )

    private val optionalSymbols = listOf(
        "_" to "Underscore",
        "@" to "At / Add",
        "*" to "Bintang",
        "~" to "Gelombang",
        "^" to "Pangkat",
        "#" to "Pagar",
        "$" to "Dolar",
        "=" to "Sama dgn",
        "\\" to "Backslash",
        "|" to "Garis tegak",
        "<" to "Kurang dari",
        ">" to "Lebih dari",
        "{" to "Kurawal buka",
        "}" to "Kurawal tutup",
        "[" to "Siku buka",
        "]" to "Siku tutup",
        "€" to "Euro",
        "£" to "Pound",
        "¥" to "Yen",
        "+" to "Tambah",
        "-" to "Kurang",
        ";" to "Titik koma",
        "\"" to "Kutip ganda",
        "'" to "Kutip tunggal",
        "%" to "Persen",
        "&" to "Dan"
    )

    private val emojiMap = mapOf(
        EmojiCategory.FACES to listOf(
            "😀", "😃", "😄", "😁", "😊", "😇", "🙂",
            "😉", "😍", "😘", "🤗", "🤔", "😌", "😴",
            "😅", "😂", "🤣", "😢", "😭", "😮", "😲",
            "😟", "😞", "😔", "😡", "😷", "🤒", "🥳"
        ),
        EmojiCategory.HANDS to listOf(
            "🙏", "👍", "👎", "👏", "🙌", "🤝", "👋",
            "👌", "✌️", "🤞", "🫶", "💪", "☝️", "👆",
            "👇", "👈", "👉", "🤲", "✋", "🖐️", "🫡"
        ),
        EmojiCategory.HEARTS to listOf(
            "❤️", "🧡", "💛", "💚", "💙", "💜", "🤍",
            "💗", "💖", "💕", "💓", "💞", "🌹", "🌸",
            "🌺", "🌻", "🌼", "💐", "✨", "⭐", "🌟"
        ),
        EmojiCategory.SYMBOLS to listOf(
            "✅", "❌", "⚠️", "❗", "❓", "📞", "💬",
            "⏰", "📅", "📍", "🏠", "🚗", "💊", "☕",
            "🍵", "🍚", "🎂", "🎁", "🎉", "☀️", "🌙",
            "🌧️", "🔥", "💰", "💵", "🕌", "📿", "🎵"
        )
    )

    override fun onCreate() {
        super.onCreate()
        prefs = KeylansPrefs(this)
        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboardHistory = ClipboardHistoryHelper(this)
        clipboardManager.addPrimaryClipChangedListener(clipboardListener)
    }

    override fun onCreateInputView(): View {
        val view = layoutInflater.inflate(R.layout.keyboard_view, null)
        bindViews(view)
        setupTopBar(view)
        setupModeChoice(view)
        setupQwertyKeys(view)
        setupSymbolsPanel(view)
        setupEmojiPanel(view)
        setupTextEditPanel(view)
        setupVoicePanel(view)
        setupClipboardPanel(view)
        applyPreferences()
        updateKeyboardKeyLabels()
        updateUndoRedoAlpha()
        showMode(KeyboardMode.CHOICE)
        return view
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        dismissVariantPopup()
        stopVoiceRecognition()
        hideVoicePreview()
        isEditSelecting = false
        updateSelectToggleUi()
        if (!restarting) {
            undoHelper.clear()
        }
        applyPreferences()
        updateEnterKeyFromEditorInfo(info)
        updateShiftForCursor()
        updateKeyboardKeyLabels()
        updateUndoRedoAlpha()
        captureCurrentClipboard()
        showMode(KeyboardMode.CHOICE)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        mainHandler.removeCallbacks(deleteRepeatRunnable)
        mainHandler.removeCallbacks(cursorRepeatRunnable)
        dismissVariantPopup()
        stopVoiceRecognition()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(deleteRepeatRunnable)
        mainHandler.removeCallbacks(cursorRepeatRunnable)
        dismissVariantPopup()
        try {
            clipboardManager.removePrimaryClipChangedListener(clipboardListener)
        } catch (_: Exception) {
            // Aman diabaikan
        }
        destroySpeechRecognizer()
        super.onDestroy()
    }

    private fun bindViews(root: View) {
        panelModeChoice = root.findViewById(R.id.panelModeChoice)
        panelQwerty = root.findViewById(R.id.panelQwerty)
        panelSymbols = root.findViewById(R.id.panelSymbols)
        panelEmoji = root.findViewById(R.id.panelEmoji)
        panelTextEdit = root.findViewById(R.id.panelTextEdit)
        panelVoice = root.findViewById(R.id.panelVoice)
        panelClipboard = root.findViewById(R.id.panelClipboard)

        btnTopUndo = root.findViewById(R.id.btnTopUndo)
        btnTopRedo = root.findViewById(R.id.btnTopRedo)

        btnModeType = root.findViewById(R.id.btnModeType)
        btnModeVoice = root.findViewById(R.id.btnModeVoice)

        rowNumbers = root.findViewById(R.id.rowNumbers)
        rowLetters1 = root.findViewById(R.id.rowLetters1)
        rowLetters2 = root.findViewById(R.id.rowLetters2)
        rowLetters3 = root.findViewById(R.id.rowLetters3)
        rowBottomQwerty = root.findViewById(R.id.rowBottomQwerty)
        rowSymbolsNumbers = root.findViewById(R.id.rowSymbolsNumbers)

        qwertyNumberButtons = listOf(
            R.id.num1, R.id.num2, R.id.num3, R.id.num4, R.id.num5,
            R.id.num6, R.id.num7, R.id.num8, R.id.num9, R.id.num0
        ).map { root.findViewById(it) }

        symbolsNumberButtons = listOf(
            R.id.symNum1, R.id.symNum2, R.id.symNum3, R.id.symNum4, R.id.symNum5,
            R.id.symNum6, R.id.symNum7, R.id.symNum8, R.id.symNum9, R.id.symNum0
        ).map { root.findViewById(it) }

        letterButtons = listOf(
            R.id.keyQ, R.id.keyW, R.id.keyE, R.id.keyR, R.id.keyT,
            R.id.keyY, R.id.keyU, R.id.keyI, R.id.keyO, R.id.keyP,
            R.id.keyA, R.id.keyS, R.id.keyD, R.id.keyF, R.id.keyG,
            R.id.keyH, R.id.keyJ, R.id.keyK, R.id.keyL,
            R.id.keyZ, R.id.keyX, R.id.keyC, R.id.keyV, R.id.keyB,
            R.id.keyN, R.id.keyM
        ).map { root.findViewById(it) }

        btnShift = root.findViewById(R.id.btnShift)
        btnEnter = root.findViewById(R.id.btnEnter)
        btnSymbolsEnter = root.findViewById(R.id.btnSymbolsEnter)
        btnComma = root.findViewById(R.id.btnComma)
        btnPeriod = root.findViewById(R.id.btnPeriod)

        containerCommonSymbols = root.findViewById(R.id.containerCommonSymbols)
        sectionOptionalSymbols = root.findViewById(R.id.sectionOptionalSymbols)
        containerOptionalSymbols = root.findViewById(R.id.containerOptionalSymbols)

        containerEmojiGrid = root.findViewById(R.id.containerEmojiGrid)
        tabEmojiFaces = root.findViewById(R.id.tabEmojiFaces)
        tabEmojiHands = root.findViewById(R.id.tabEmojiHands)
        tabEmojiHearts = root.findViewById(R.id.tabEmojiHearts)
        tabEmojiSymbols = root.findViewById(R.id.tabEmojiSymbols)

        btnEditSelectToggle = root.findViewById(R.id.btnEditSelectToggle)

        tvVoiceStatus = root.findViewById(R.id.tvVoiceStatus)
        tvVoiceBtnLabel = root.findViewById(R.id.tvVoiceBtnLabel)
        tvVoiceHint = root.findViewById(R.id.tvVoiceHint)
        btnVoiceToggle = root.findViewById(R.id.btnVoiceToggle)
        ivVoiceIcon = root.findViewById(R.id.ivVoiceIcon)
        cardVoicePreview = root.findViewById(R.id.cardVoicePreview)
        tvVoicePreviewLabel = root.findViewById(R.id.tvVoicePreviewLabel)
        tvVoicePreviewText = root.findViewById(R.id.tvVoicePreviewText)
        tvVoicePreviewRaw = root.findViewById(R.id.tvVoicePreviewRaw)
        btnVoiceInsertRaw = root.findViewById(R.id.btnVoiceInsertRaw)

        containerClipboardItems = root.findViewById(R.id.containerClipboardItems)
        tvClipboardEmpty = root.findViewById(R.id.tvClipboardEmpty)
        scrollClipboard = root.findViewById(R.id.scrollClipboard)
        tvClipboardNotice = root.findViewById(R.id.tvClipboardNotice)
        btnClipboardSelectMode = root.findViewById(R.id.btnClipboardSelectMode)
        btnClearClipboard = root.findViewById(R.id.btnClearClipboard)
        barClipboardConfirm = root.findViewById(R.id.barClipboardConfirm)
        tvClipboardConfirmMsg = root.findViewById(R.id.tvClipboardConfirmMsg)
    }

    private fun applyPreferences() {
        val size = prefs.keyboardSize
        val rowPx = dp(size.rowHeightDp)
        val numPx = dp(size.numberRowHeightDp)
        val choicePx = dp(size.choiceHeightDp)

        rowNumbers?.visibility = if (prefs.showNumberRow) View.VISIBLE else View.GONE
        sectionOptionalSymbols?.visibility = if (prefs.showOptionalSymbols) View.VISIBLE else View.GONE

        setViewHeight(btnModeType, choicePx)
        setViewHeight(btnModeVoice, choicePx)
        setViewHeight(rowNumbers, numPx)
        setViewHeight(rowSymbolsNumbers, numPx)
        setViewHeight(rowLetters1, rowPx)
        setViewHeight(rowLetters2, rowPx)
        setViewHeight(rowLetters3, rowPx)
        setViewHeight(rowBottomQwerty, rowPx)

        for (btn in letterButtons) {
            btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, size.keyTextSp)
        }
        for (btn in qwertyNumberButtons) {
            btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, size.numberTextSp)
        }
        for (btn in symbolsNumberButtons) {
            btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, size.numberTextSp)
        }
        btnComma?.setTextSize(TypedValue.COMPLEX_UNIT_SP, size.keyTextSp + 2f)
        btnPeriod?.setTextSize(TypedValue.COMPLEX_UNIT_SP, size.keyTextSp + 2f)
    }

    private fun setupTopBar(root: View) {
        root.findViewById<View>(R.id.btnTopMode).setOnClickListener { v ->
            triggerHaptic(v)
            stopVoiceRecognition()
            showMode(KeyboardMode.CHOICE)
        }

        btnTopUndo?.setOnClickListener { v ->
            triggerHaptic(v)
            currentInputConnection?.let { ic ->
                undoHelper.undo(ic)
                updateUndoRedoAlpha()
            }
        }

        btnTopRedo?.setOnClickListener { v ->
            triggerHaptic(v)
            currentInputConnection?.let { ic ->
                undoHelper.redo(ic)
                updateUndoRedoAlpha()
            }
        }

        root.findViewById<View>(R.id.btnTopEdit).setOnClickListener { v ->
            triggerHaptic(v)
            if (currentMode == KeyboardMode.TEXT_EDIT) {
                showMode(lastOverlayReturnMode)
            } else {
                stopVoiceRecognition()
                showMode(KeyboardMode.TEXT_EDIT)
            }
        }

        root.findViewById<View>(R.id.btnTopEmoji).setOnClickListener { v ->
            triggerHaptic(v)
            if (currentMode == KeyboardMode.EMOJI) {
                showMode(lastOverlayReturnMode)
            } else {
                stopVoiceRecognition()
                renderEmojiCategory(currentEmojiCategory)
                showMode(KeyboardMode.EMOJI)
            }
        }

        root.findViewById<View>(R.id.btnTopClipboard).setOnClickListener { v ->
            triggerHaptic(v)
            if (currentMode == KeyboardMode.CLIPBOARD) {
                showMode(lastOverlayReturnMode)
            } else {
                stopVoiceRecognition()
                resetClipboardOverlayState()
                captureCurrentClipboard()
                renderClipboardList()
                showMode(KeyboardMode.CLIPBOARD)
            }
        }

        root.findViewById<View>(R.id.btnTopSettings).setOnClickListener { v ->
            triggerHaptic(v)
            stopVoiceRecognition()
            openMainActivity(requestMic = false)
        }
    }

    private fun setupModeChoice(root: View) {
        root.findViewById<View>(R.id.btnModeType).setOnClickListener { v ->
            triggerHaptic(v)
            updateShiftForCursor()
            updateKeyboardKeyLabels()
            showMode(KeyboardMode.QWERTY)
        }

        root.findViewById<View>(R.id.btnModeVoice).setOnClickListener { v ->
            triggerHaptic(v)
            openVoiceModeOrRequestPermission()
        }
    }

    private fun setupQwertyKeys(root: View) {
        // Number row (1-0) + long-press variants
        setupNumberButtons(qwertyNumberButtons)

        // Letter keys + optional long-press punctuation
        letterButtons.forEachIndexed { index, button ->
            val baseLetter = allLetters[index]
            button.setOnClickListener { v ->
                triggerHaptic(v)
                val out = if (shiftState == ShiftState.LOWER) baseLetter else baseLetter.uppercase()
                commitTextWithUndo(out)

                if (shiftState == ShiftState.SINGLE_UPPER) {
                    shiftState = ShiftState.LOWER
                    updateKeyboardKeyLabels()
                }
            }

            button.setOnLongClickListener { v ->
                if (!prefs.longPressPunctuation) return@setOnLongClickListener false
                val punct = letterLongPressMap[baseLetter] ?: return@setOnLongClickListener false
                triggerHaptic(v)
                commitTextWithUndo(punct)
                true
            }
        }

        // Shift single-tap vs double-tap Caps Lock (<= 350ms)
        btnShift?.setOnClickListener { v ->
            triggerHaptic(v)
            val now = SystemClock.uptimeMillis()
            shiftState = when (shiftState) {
                ShiftState.LOWER -> {
                    lastShiftTapTimeMs = now
                    ShiftState.SINGLE_UPPER
                }
                ShiftState.SINGLE_UPPER -> {
                    if (now - lastShiftTapTimeMs <= CAPS_LOCK_DOUBLE_TAP_MS) {
                        lastShiftTapTimeMs = 0L
                        ShiftState.CAPS_LOCK
                    } else {
                        lastShiftTapTimeMs = now
                        ShiftState.LOWER
                    }
                }
                ShiftState.CAPS_LOCK -> {
                    lastShiftTapTimeMs = 0L
                    ShiftState.LOWER
                }
            }
            updateKeyboardKeyLabels()
        }

        root.findViewById<View>(R.id.btnSymbols).setOnClickListener { v ->
            triggerHaptic(v)
            showMode(KeyboardMode.SYMBOLS)
        }

        btnComma?.setOnClickListener { v ->
            triggerHaptic(v)
            commitTextWithUndo(",")
        }

        root.findViewById<View>(R.id.btnSpace).setOnClickListener { v ->
            triggerHaptic(v)
            commitTextWithUndo(" ")
        }

        btnPeriod?.setOnClickListener { v ->
            triggerHaptic(v)
            commitTextWithUndo(".")
            if (shiftState == ShiftState.LOWER) {
                shiftState = ShiftState.SINGLE_UPPER
                updateKeyboardKeyLabels()
            }
        }

        root.findViewById<View>(R.id.btnQuickVoice).setOnClickListener { v ->
            triggerHaptic(v)
            openVoiceModeOrRequestPermission()
        }

        btnEnter?.setOnClickListener { v ->
            triggerHaptic(v)
            handleEnterAction()
        }

        attachRepeatDelete(root.findViewById(R.id.btnDelete))
    }

    private fun setupNumberButtons(buttons: List<Button>) {
        buttons.forEachIndexed { index, button ->
            val digit = numberDigits[index]
            button.setOnClickListener { v ->
                triggerHaptic(v)
                commitTextWithUndo(digit)
            }
            button.setOnLongClickListener { v ->
                val variants = numberVariantsMap[digit] ?: return@setOnLongClickListener false
                triggerHaptic(v)
                showVariantPopup(v, variants)
                true
            }
        }
    }

    private fun showVariantPopup(anchor: View, variants: List<String>) {
        dismissVariantPopup()
        val popupView = LayoutInflater.from(this).inflate(R.layout.popup_variants, null)
        val container = popupView.findViewById<LinearLayout>(R.id.popupVariantContainer)

        val btnSize = dp(42)
        for (symbol in variants) {
            val tv = TextView(this).apply {
                text = symbol
                textSize = 21f
                setTextColor(ContextCompat.getColor(this@KeylansIME, R.color.text_white))
                gravity = Gravity.CENTER
                background = ContextCompat.getDrawable(this@KeylansIME, R.drawable.bg_topbar_btn_flat)
                layoutParams = LinearLayout.LayoutParams(btnSize, btnSize).apply {
                    marginEnd = dp(2)
                }
                setOnClickListener { v ->
                    triggerHaptic(v)
                    commitTextWithUndo(symbol)
                    dismissVariantPopup()
                }
            }
            container.addView(tv)
        }

        popupView.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val popupW = popupView.measuredWidth
        val popupH = popupView.measuredHeight

        val popup = PopupWindow(popupView, popupW, popupH, true).apply {
            isOutsideTouchable = true
            elevation = 8f
        }
        variantPopup = popup

        val loc = IntArray(2)
        anchor.getLocationInWindow(loc)
        val screenW = resources.displayMetrics.widthPixels
        var x = loc[0] + (anchor.width - popupW) / 2
        if (x < dp(4)) x = dp(4)
        if (x + popupW > screenW - dp(4)) x = screenW - popupW - dp(4)
        val y = (loc[1] - popupH - dp(6)).coerceAtLeast(dp(4))
        popup.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y)
    }

    private fun dismissVariantPopup() {
        try {
            variantPopup?.dismiss()
        } catch (_: Exception) {
            // Aman diabaikan
        }
        variantPopup = null
    }

    private fun setupSymbolsPanel(root: View) {
        setupNumberButtons(symbolsNumberButtons)

        populateSymbolGrid(containerCommonSymbols, commonSymbols, largeCommon = true)
        populateSymbolGrid(containerOptionalSymbols, optionalSymbols, largeCommon = false)

        root.findViewById<View>(R.id.btnSymbolsBackAbc).setOnClickListener { v ->
            triggerHaptic(v)
            showMode(KeyboardMode.QWERTY)
        }
        root.findViewById<View>(R.id.btnSymbolsSpace).setOnClickListener { v ->
            triggerHaptic(v)
            commitTextWithUndo(" ")
        }
        btnSymbolsEnter?.setOnClickListener { v ->
            triggerHaptic(v)
            handleEnterAction()
        }
        attachRepeatDelete(root.findViewById(R.id.btnSymbolsDelete))
    }

    private fun populateSymbolGrid(
        container: LinearLayout?,
        items: List<Pair<String, String>>,
        largeCommon: Boolean
    ) {
        if (container == null) return
        container.removeAllViews()
        val columns = 4
        val rows = items.chunked(columns)

        for (rowItems in rows) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(if (largeCommon) 48 else 50)
                ).apply {
                    bottomMargin = dp(4)
                }
            }

            for ((symbol, label) in rowItems) {
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    isClickable = true
                    isFocusable = true
                    background = ContextCompat.getDrawable(this@KeylansIME, R.drawable.bg_key_normal)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                        marginStart = dp(2)
                        marginEnd = dp(2)
                    }
                    setPadding(dp(2), dp(2), dp(2), dp(2))
                    setOnClickListener { v ->
                        triggerHaptic(v)
                        commitTextWithUndo(symbol)
                    }
                }

                val tvSym = TextView(this).apply {
                    text = symbol
                    textSize = if (largeCommon) 21f else 19f
                    setTextColor(ContextCompat.getColor(this@KeylansIME, R.color.text_primary))
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    includeFontPadding = false
                }

                val tvName = TextView(this).apply {
                    text = label
                    textSize = 9.5f
                    setTextColor(ContextCompat.getColor(this@KeylansIME, R.color.text_secondary))
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    includeFontPadding = false
                }

                cell.addView(tvSym)
                cell.addView(tvName)
                rowLayout.addView(cell)
            }

            // Filler agar kolom terakhir tetap rata kiri rapi
            repeat(columns - rowItems.size) {
                val spacer = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                        marginStart = dp(2)
                        marginEnd = dp(2)
                    }
                }
                rowLayout.addView(spacer)
            }
            container.addView(rowLayout)
        }
    }

    private fun setupEmojiPanel(root: View) {
        tabEmojiFaces?.setOnClickListener { v ->
            triggerHaptic(v)
            renderEmojiCategory(EmojiCategory.FACES)
        }
        tabEmojiHands?.setOnClickListener { v ->
            triggerHaptic(v)
            renderEmojiCategory(EmojiCategory.HANDS)
        }
        tabEmojiHearts?.setOnClickListener { v ->
            triggerHaptic(v)
            renderEmojiCategory(EmojiCategory.HEARTS)
        }
        tabEmojiSymbols?.setOnClickListener { v ->
            triggerHaptic(v)
            renderEmojiCategory(EmojiCategory.SYMBOLS)
        }

        root.findViewById<View>(R.id.btnEmojiBackAbc).setOnClickListener { v ->
            triggerHaptic(v)
            showMode(KeyboardMode.QWERTY)
        }
        root.findViewById<View>(R.id.btnEmojiSpace).setOnClickListener { v ->
            triggerHaptic(v)
            commitTextWithUndo(" ")
        }
        attachRepeatDelete(root.findViewById(R.id.btnEmojiDelete))
        renderEmojiCategory(EmojiCategory.FACES)
    }

    private fun renderEmojiCategory(category: EmojiCategory) {
        currentEmojiCategory = category
        val tabPairs = listOf(
            tabEmojiFaces to EmojiCategory.FACES,
            tabEmojiHands to EmojiCategory.HANDS,
            tabEmojiHearts to EmojiCategory.HEARTS,
            tabEmojiSymbols to EmojiCategory.SYMBOLS
        )
        for ((tab, cat) in tabPairs) {
            val active = cat == category
            tab?.setBackgroundResource(if (active) R.drawable.bg_chip_selected else R.drawable.bg_chip_normal)
            tab?.setTextColor(
                ContextCompat.getColor(this, if (active) R.color.text_white else R.color.text_primary)
            )
        }

        val container = containerEmojiGrid ?: return
        container.removeAllViews()
        val emojis = emojiMap[category].orEmpty()
        val columns = 7
        for (rowItems in emojis.chunked(columns)) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(44)
                ).apply {
                    bottomMargin = dp(4)
                }
            }
            for (emoji in rowItems) {
                val tv = TextView(this).apply {
                    text = emoji
                    textSize = 23f
                    gravity = Gravity.CENTER
                    isClickable = true
                    isFocusable = true
                    background = ContextCompat.getDrawable(this@KeylansIME, R.drawable.bg_key_normal)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                        marginStart = dp(1.5f)
                        marginEnd = dp(1.5f)
                    }
                    setOnClickListener { v ->
                        triggerHaptic(v)
                        commitTextWithUndo(emoji)
                    }
                }
                rowLayout.addView(tv)
            }
            repeat(columns - rowItems.size) {
                val spacer = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                }
                rowLayout.addView(spacer)
            }
            container.addView(rowLayout)
        }
    }

    private fun setupTextEditPanel(root: View) {
        root.findViewById<View>(R.id.btnCloseTextEdit).setOnClickListener { v ->
            triggerHaptic(v)
            showMode(lastOverlayReturnMode)
        }

        attachRepeatCursor(root.findViewById(R.id.btnEditUp), KeyEvent.KEYCODE_DPAD_UP)
        attachRepeatCursor(root.findViewById(R.id.btnEditDown), KeyEvent.KEYCODE_DPAD_DOWN)
        attachRepeatCursor(root.findViewById(R.id.btnEditLeft), KeyEvent.KEYCODE_DPAD_LEFT)
        attachRepeatCursor(root.findViewById(R.id.btnEditRight), KeyEvent.KEYCODE_DPAD_RIGHT)

        btnEditSelectToggle?.setOnClickListener { v ->
            triggerHaptic(v)
            isEditSelecting = !isEditSelecting
            updateSelectToggleUi()
        }

        root.findViewById<View>(R.id.btnEditSelectAll).setOnClickListener { v ->
            triggerHaptic(v)
            currentInputConnection?.performContextMenuAction(android.R.id.selectAll)
        }
        root.findViewById<View>(R.id.btnEditCopy).setOnClickListener { v ->
            triggerHaptic(v)
            currentInputConnection?.performContextMenuAction(android.R.id.copy)
            captureCurrentClipboard()
        }
        root.findViewById<View>(R.id.btnEditCut).setOnClickListener { v ->
            triggerHaptic(v)
            currentInputConnection?.performContextMenuAction(android.R.id.cut)
            captureCurrentClipboard()
        }
        root.findViewById<View>(R.id.btnEditPaste).setOnClickListener { v ->
            triggerHaptic(v)
            currentInputConnection?.performContextMenuAction(android.R.id.paste)
        }
        root.findViewById<View>(R.id.btnEditHome).setOnClickListener { v ->
            triggerHaptic(v)
            sendCursorKey(KeyEvent.KEYCODE_MOVE_HOME)
        }
        root.findViewById<View>(R.id.btnEditEnd).setOnClickListener { v ->
            triggerHaptic(v)
            sendCursorKey(KeyEvent.KEYCODE_MOVE_END)
        }
        attachRepeatDelete(root.findViewById(R.id.btnEditDelete))
    }

    private fun updateSelectToggleUi() {
        btnEditSelectToggle?.let { btn ->
            if (isEditSelecting) {
                btn.setText(R.string.edit_select_on)
                btn.setBackgroundResource(R.drawable.bg_key_action)
            } else {
                btn.setText(R.string.edit_select_toggle)
                btn.setBackgroundResource(R.drawable.bg_key_mode)
            }
        }
    }

    private fun attachRepeatCursor(view: View, keyCode: Int) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    triggerHaptic(v)
                    activeCursorKeyCode = keyCode
                    sendCursorKey(keyCode)
                    mainHandler.removeCallbacks(cursorRepeatRunnable)
                    mainHandler.postDelayed(cursorRepeatRunnable, CURSOR_INITIAL_DELAY_MS)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    mainHandler.removeCallbacks(cursorRepeatRunnable)
                    v.performClick()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    mainHandler.removeCallbacks(cursorRepeatRunnable)
                    true
                }
                else -> false
            }
        }
    }

    private fun sendCursorKey(keyCode: Int) {
        val ic = currentInputConnection ?: return
        val meta = if (isEditSelecting) KeyEvent.META_SHIFT_ON else 0
        val now = SystemClock.uptimeMillis()
        ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, meta))
        ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, meta))
    }

    private fun setupVoicePanel(root: View) {
        btnVoiceToggle?.setOnClickListener { v ->
            triggerHaptic(v)
            if (!hasMicPermission()) {
                stopVoiceRecognition()
                openMainActivity(requestMic = true)
                return@setOnClickListener
            }

            if (isListening) {
                stopVoiceRecognition()
            } else {
                hideVoicePreview()
                startVoiceRecognition()
            }
        }

        root.findViewById<View>(R.id.btnVoiceInsertClean).setOnClickListener { v ->
            triggerHaptic(v)
            if (pendingVoiceClean.isNotEmpty()) {
                commitSpokenText(pendingVoiceClean)
                tvVoiceHint?.text = getString(R.string.voice_last_result, pendingVoiceClean)
            }
            hideVoicePreview()
        }

        btnVoiceInsertRaw?.setOnClickListener { v ->
            triggerHaptic(v)
            if (pendingVoiceRaw.isNotEmpty()) {
                commitSpokenText(pendingVoiceRaw)
                tvVoiceHint?.text = getString(R.string.voice_last_result, pendingVoiceRaw)
            }
            hideVoicePreview()
        }

        root.findViewById<View>(R.id.btnVoiceDiscard).setOnClickListener { v ->
            triggerHaptic(v)
            hideVoicePreview()
        }

        root.findViewById<View>(R.id.btnBackModeVoice).setOnClickListener { v ->
            triggerHaptic(v)
            stopVoiceRecognition()
            showMode(KeyboardMode.CHOICE)
        }

        root.findViewById<View>(R.id.btnSwitchToType).setOnClickListener { v ->
            triggerHaptic(v)
            stopVoiceRecognition()
            updateShiftForCursor()
            updateKeyboardKeyLabels()
            showMode(KeyboardMode.QWERTY)
        }

        attachRepeatDelete(root.findViewById(R.id.btnVoiceDelete))
    }

    private fun openVoiceModeOrRequestPermission() {
        if (!hasMicPermission()) {
            openMainActivity(requestMic = true)
            return
        }
        resetVoiceUiIdle()
        showMode(KeyboardMode.VOICE)
    }

    private fun showVoicePreview(raw: String, cleaned: String) {
        pendingVoiceRaw = raw
        pendingVoiceClean = cleaned
        val isChanged = cleaned != raw && prefs.cleanSpeech

        tvVoicePreviewLabel?.setText(
            if (prefs.cleanSpeech) R.string.voice_preview_label_clean else R.string.voice_preview_label_raw
        )
        tvVoicePreviewText?.text = cleaned

        if (isChanged) {
            tvVoicePreviewRaw?.text = getString(R.string.voice_preview_raw_compare, raw)
            tvVoicePreviewRaw?.visibility = View.VISIBLE
            btnVoiceInsertRaw?.visibility = View.VISIBLE
        } else {
            tvVoicePreviewRaw?.visibility = View.GONE
            btnVoiceInsertRaw?.visibility = View.GONE
        }

        cardVoicePreview?.visibility = View.VISIBLE
    }

    private fun hideVoicePreview() {
        pendingVoiceRaw = ""
        pendingVoiceClean = ""
        cardVoicePreview?.visibility = View.GONE
    }

    private fun setupClipboardPanel(root: View) {
        btnClipboardSelectMode?.setOnClickListener { v ->
            triggerHaptic(v)
            hideClipboardNotice()
            hideClipboardConfirm()
            isClipboardSelectMode = !isClipboardSelectMode
            selectedClipboardTexts.clear()
            updateClipboardHeaderButtons()
            renderClipboardList()
        }

        btnClearClipboard?.setOnClickListener { v ->
            triggerHaptic(v)
            hideClipboardNotice()
            if (isClipboardSelectMode) {
                if (selectedClipboardTexts.isEmpty()) return@setOnClickListener
                val toDelete = selectedClipboardTexts.toSet()
                showClipboardConfirm(getString(R.string.clipboard_confirm_selected, toDelete.size)) {
                    clipboardHistory.deleteTexts(toDelete)
                    isClipboardSelectMode = false
                    selectedClipboardTexts.clear()
                    updateClipboardHeaderButtons()
                    renderClipboardList()
                }
            } else {
                val hasUnpinned = clipboardHistory.getItems().any { !it.pinned }
                if (!hasUnpinned) return@setOnClickListener
                showClipboardConfirm(getString(R.string.clipboard_confirm_unpinned)) {
                    clipboardHistory.clearUnpinned()
                    renderClipboardList()
                }
            }
        }

        root.findViewById<View>(R.id.btnClipboardConfirmNo).setOnClickListener { v ->
            triggerHaptic(v)
            hideClipboardConfirm()
        }

        root.findViewById<View>(R.id.btnClipboardConfirmYes).setOnClickListener { v ->
            triggerHaptic(v)
            val action = pendingClipboardConfirmAction
            hideClipboardConfirm()
            action?.invoke()
        }

        root.findViewById<View>(R.id.btnCloseClipboard).setOnClickListener { v ->
            triggerHaptic(v)
            resetClipboardOverlayState()
            showMode(lastOverlayReturnMode)
        }
    }

    private fun resetClipboardOverlayState() {
        isClipboardSelectMode = false
        selectedClipboardTexts.clear()
        hideClipboardConfirm()
        hideClipboardNotice()
        updateClipboardHeaderButtons()
    }

    private fun updateClipboardHeaderButtons() {
        if (isClipboardSelectMode) {
            btnClipboardSelectMode?.setText(R.string.clipboard_cancel)
            btnClearClipboard?.text = getString(R.string.clipboard_delete_selected, selectedClipboardTexts.size)
        } else {
            btnClipboardSelectMode?.setText(R.string.clipboard_select)
            btnClearClipboard?.setText(R.string.clipboard_clear)
        }
    }

    private fun showClipboardConfirm(message: String, onConfirm: () -> Unit) {
        pendingClipboardConfirmAction = onConfirm
        tvClipboardConfirmMsg?.text = message
        barClipboardConfirm?.visibility = View.VISIBLE
    }

    private fun hideClipboardConfirm() {
        pendingClipboardConfirmAction = null
        barClipboardConfirm?.visibility = View.GONE
    }

    private fun showClipboardNotice(message: String) {
        tvClipboardNotice?.text = message
        tvClipboardNotice?.visibility = View.VISIBLE
    }

    private fun hideClipboardNotice() {
        tvClipboardNotice?.visibility = View.GONE
    }

    private fun showMode(mode: KeyboardMode) {
        dismissVariantPopup()
        val isOverlay = mode == KeyboardMode.CLIPBOARD ||
            mode == KeyboardMode.EMOJI ||
            mode == KeyboardMode.TEXT_EDIT
        if (!isOverlay) {
            lastOverlayReturnMode = mode
        }
        currentMode = mode
        panelModeChoice?.visibility = if (mode == KeyboardMode.CHOICE) View.VISIBLE else View.GONE
        panelQwerty?.visibility = if (mode == KeyboardMode.QWERTY) View.VISIBLE else View.GONE
        panelSymbols?.visibility = if (mode == KeyboardMode.SYMBOLS) View.VISIBLE else View.GONE
        panelEmoji?.visibility = if (mode == KeyboardMode.EMOJI) View.VISIBLE else View.GONE
        panelTextEdit?.visibility = if (mode == KeyboardMode.TEXT_EDIT) View.VISIBLE else View.GONE
        panelVoice?.visibility = if (mode == KeyboardMode.VOICE) View.VISIBLE else View.GONE
        panelClipboard?.visibility = if (mode == KeyboardMode.CLIPBOARD) View.VISIBLE else View.GONE
    }

    private fun updateKeyboardKeyLabels() {
        val isUpper = shiftState != ShiftState.LOWER
        letterButtons.forEachIndexed { index, button ->
            val base = allLetters[index]
            button.text = if (isUpper) base.uppercase() else base.lowercase()
        }

        btnShift?.let { shiftButton ->
            when (shiftState) {
                ShiftState.LOWER -> {
                    shiftButton.text = "⇧"
                    shiftButton.contentDescription = getString(R.string.key_shift)
                    shiftButton.setBackgroundResource(R.drawable.bg_key_mode)
                }
                ShiftState.SINGLE_UPPER -> {
                    shiftButton.text = "⇧"
                    shiftButton.contentDescription = getString(R.string.key_shift)
                    shiftButton.setBackgroundResource(R.drawable.bg_key_action)
                }
                ShiftState.CAPS_LOCK -> {
                    shiftButton.text = "⇪"
                    shiftButton.contentDescription = getString(R.string.key_capslock_on)
                    shiftButton.setBackgroundResource(R.drawable.bg_key_capslock)
                }
            }
        }
    }

    private fun updateEnterKeyFromEditorInfo(info: EditorInfo?) {
        if (info == null) {
            currentImeAction = EditorInfo.IME_ACTION_NONE
            isMultiLineField = false
            btnEnter?.setText(R.string.key_enter_default)
            btnSymbolsEnter?.setText(R.string.key_enter_default)
            return
        }

        isMultiLineField = (info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        currentImeAction = info.imeOptions and EditorInfo.IME_MASK_ACTION
        val labelRes = when (currentImeAction) {
            EditorInfo.IME_ACTION_SEND -> R.string.key_enter_send
            EditorInfo.IME_ACTION_SEARCH -> R.string.key_enter_search
            EditorInfo.IME_ACTION_DONE -> R.string.key_enter_done
            EditorInfo.IME_ACTION_NEXT -> R.string.key_enter_next
            EditorInfo.IME_ACTION_GO -> R.string.key_enter_go
            else -> R.string.key_enter_default
        }
        btnEnter?.setText(labelRes)
        btnSymbolsEnter?.setText(labelRes)
    }

    private fun handleEnterAction() {
        val ic = currentInputConnection ?: return
        val hasExplicitAction = currentImeAction == EditorInfo.IME_ACTION_SEND ||
            currentImeAction == EditorInfo.IME_ACTION_SEARCH ||
            currentImeAction == EditorInfo.IME_ACTION_GO ||
            currentImeAction == EditorInfo.IME_ACTION_NEXT ||
            currentImeAction == EditorInfo.IME_ACTION_DONE

        if (hasExplicitAction && (!isMultiLineField || currentImeAction == EditorInfo.IME_ACTION_SEND)) {
            val handled = ic.performEditorAction(currentImeAction)
            if (!handled) {
                commitTextWithUndo("\n")
            }
        } else {
            commitTextWithUndo("\n")
        }
    }

    private fun updateShiftForCursor() {
        if (shiftState == ShiftState.CAPS_LOCK) return
        val ic = currentInputConnection ?: run {
            shiftState = ShiftState.SINGLE_UPPER
            return
        }
        val textBefore = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
        shiftState = if (textBefore.isEmpty() || textBefore.endsWith("\n") || textBefore.endsWith(". ")) {
            ShiftState.SINGLE_UPPER
        } else {
            ShiftState.LOWER
        }
    }

    private fun commitTextWithUndo(text: String) {
        val ic = currentInputConnection ?: return
        if (ic.commitText(text, 1)) {
            undoHelper.recordInsert(text)
            updateUndoRedoAlpha()
        }
    }

    private fun updateUndoRedoAlpha() {
        btnTopUndo?.alpha = if (undoHelper.canUndo()) 1f else 0.55f
        btnTopRedo?.alpha = if (undoHelper.canRedo()) 1f else 0.55f
    }

    private fun attachRepeatDelete(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    triggerHaptic(v)
                    deleteOneCharacter()
                    mainHandler.removeCallbacks(deleteRepeatRunnable)
                    mainHandler.postDelayed(deleteRepeatRunnable, DELETE_INITIAL_DELAY_MS)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    mainHandler.removeCallbacks(deleteRepeatRunnable)
                    v.performClick()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    mainHandler.removeCallbacks(deleteRepeatRunnable)
                    true
                }
                else -> false
            }
        }
    }

    private fun deleteOneCharacter() {
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            val deletedStr = selected.toString()
            if (ic.commitText("", 1)) {
                undoHelper.recordDelete(deletedStr)
                updateUndoRedoAlpha()
            }
        } else {
            val charBefore = ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
            val deleted = ic.deleteSurroundingText(1, 0)
            if (deleted) {
                if (charBefore.isNotEmpty()) {
                    undoHelper.recordDelete(charBefore)
                    updateUndoRedoAlpha()
                }
            } else {
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            }
        }
    }

    // --- CLIPBOARD ---

    private fun captureCurrentClipboard() {
        try {
            val clip = clipboardManager.primaryClip ?: return
            if (clip.itemCount <= 0) return
            val text = clip.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
            if (text.isNotBlank()) {
                clipboardHistory.saveText(text)
            }
        } catch (_: Exception) {
            // Beberapa ROM membatasi akses clipboard pada kondisi tertentu
        }
    }

    private fun renderClipboardList() {
        val container = containerClipboardItems ?: return
        container.removeAllViews()

        val items = clipboardHistory.getItems()
        if (items.isEmpty()) {
            tvClipboardEmpty?.visibility = View.VISIBLE
            scrollClipboard?.visibility = View.GONE
            return
        }

        tvClipboardEmpty?.visibility = View.GONE
        scrollClipboard?.visibility = View.VISIBLE

        val inflater = LayoutInflater.from(this)
        for (item in items) {
            val row = inflater.inflate(R.layout.item_clipboard, container, false)
            val checkBox = row.findViewById<CheckBox>(R.id.cbClipboardSelect)
            val tvPinBadge = row.findViewById<TextView>(R.id.tvPinBadge)
            val tvText = row.findViewById<TextView>(R.id.tvClipboardItem)
            val btnPin = row.findViewById<ImageButton>(R.id.btnPinClipboardItem)

            tvText.text = item.text
            tvPinBadge.visibility = if (item.pinned) View.VISIBLE else View.GONE
            btnPin.setImageResource(if (item.pinned) R.drawable.ic_pin else R.drawable.ic_pin_outline)

            if (isClipboardSelectMode) {
                checkBox.visibility = View.VISIBLE
                checkBox.isChecked = item.text in selectedClipboardTexts
                btnPin.visibility = View.GONE
            } else {
                checkBox.visibility = View.GONE
                btnPin.visibility = View.VISIBLE
            }

            row.setOnClickListener { v ->
                triggerHaptic(v)
                if (isClipboardSelectMode) {
                    if (item.text in selectedClipboardTexts) {
                        selectedClipboardTexts.remove(item.text)
                        checkBox.isChecked = false
                    } else {
                        selectedClipboardTexts.add(item.text)
                        checkBox.isChecked = true
                    }
                    updateClipboardHeaderButtons()
                } else {
                    commitTextWithUndo(item.text)
                    resetClipboardOverlayState()
                    showMode(lastOverlayReturnMode)
                }
            }

            btnPin.setOnClickListener { v ->
                triggerHaptic(v)
                hideClipboardNotice()
                when (clipboardHistory.togglePin(item.text)) {
                    PinResult.LIMIT_REACHED -> {
                        showClipboardNotice(getString(R.string.clipboard_pin_limit))
                    }
                    PinResult.PINNED, PinResult.UNPINNED -> {
                        renderClipboardList()
                    }
                }
            }

            container.addView(row)
        }
    }

    // --- VOICE TO TEXT (SpeechRecognizer id-ID + anti-belibet) ---

    private fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun openMainActivity(requestMic: Boolean) {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (requestMic) {
                putExtra(MainActivity.EXTRA_REQUEST_MIC, true)
            }
        }
        startActivity(intent)
    }

    private fun ensureSpeechRecognizer(): SpeechRecognizer? {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            tvVoiceStatus?.setText(R.string.voice_error_unavailable)
            return null
        }
        if (speechRecognizer == null) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(createRecognitionListener())
            }
        }
        return speechRecognizer
    }

    private fun startVoiceRecognition() {
        val recognizer = ensureSpeechRecognizer() ?: return

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, VOICE_LOCALE)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, VOICE_LOCALE)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

        try {
            isListening = true
            setVoiceUiListening()
            recognizer.startListening(intent)
        } catch (_: Exception) {
            isListening = false
            resetVoiceUiIdle()
            tvVoiceStatus?.setText(R.string.voice_error_generic)
        }
    }

    private fun stopVoiceRecognition() {
        if (isListening) {
            isListening = false
            try {
                speechRecognizer?.stopListening()
            } catch (_: Exception) {
                // Abaikan jika recognizer sudah berhenti
            }
        }
        resetVoiceUiIdle()
    }

    private fun destroySpeechRecognizer() {
        isListening = false
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
            // Abaikan error saat pelepasan resource
        }
        speechRecognizer = null
    }

    private fun setVoiceUiListening() {
        tvVoiceStatus?.setText(R.string.voice_status_listening)
        tvVoiceBtnLabel?.setText(R.string.voice_btn_stop)
        btnVoiceToggle?.setBackgroundResource(R.drawable.bg_btn_voice_listening)
        btnVoiceToggle?.contentDescription = getString(R.string.voice_btn_stop)
        ivVoiceIcon?.setImageResource(R.drawable.ic_stop)
    }

    private fun resetVoiceUiIdle() {
        tvVoiceStatus?.setText(R.string.voice_status_idle)
        tvVoiceBtnLabel?.setText(R.string.voice_btn_start)
        btnVoiceToggle?.setBackgroundResource(R.drawable.bg_btn_voice_idle)
        btnVoiceToggle?.contentDescription = getString(R.string.voice_btn_start)
        ivVoiceIcon?.setImageResource(R.drawable.ic_mic)
    }

    private fun commitSpokenText(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return

        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
        val needsLeadingSpace = before.isNotEmpty() && !before[0].isWhitespace()
        val finalText = if (needsLeadingSpace) " $text" else text
        commitTextWithUndo(finalText)
    }

    private fun createRecognitionListener(): RecognitionListener {
        return object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                isListening = true
                setVoiceUiListening()
            }

            override fun onBeginningOfSpeech() {
                tvVoiceStatus?.setText(R.string.voice_status_listening)
            }

            override fun onRmsChanged(rmsdB: Float) = Unit

            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                tvVoiceStatus?.setText(R.string.voice_status_processing)
            }

            override fun onError(error: Int) {
                isListening = false
                resetVoiceUiIdle()
                if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                    destroySpeechRecognizer()
                }
                val messageRes = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> R.string.voice_error_no_match
                    SpeechRecognizer.ERROR_NETWORK,
                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> R.string.voice_error_network
                    SpeechRecognizer.ERROR_AUDIO -> R.string.voice_error_audio
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> R.string.voice_error_permission
                    else -> R.string.voice_error_generic
                }
                tvVoiceStatus?.setText(messageRes)
            }

            override fun onResults(results: Bundle?) {
                isListening = false
                resetVoiceUiIdle()
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val raw = matches?.firstOrNull().orEmpty().trim()
                if (raw.isNotEmpty()) {
                    val cleaned = if (prefs.cleanSpeech) {
                        IndonesianSpeechCleaner.clean(raw).ifEmpty { raw }
                    } else {
                        raw
                    }
                    showVoicePreview(raw = raw, cleaned = cleaned)
                } else {
                    tvVoiceStatus?.setText(R.string.voice_error_no_match)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty()) {
                    tvVoiceHint?.text = partial
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        }
    }

    // --- UTILITIES ---

    private fun triggerHaptic(view: View) {
        if (!prefs.hapticFeedback) return
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    private fun setViewHeight(view: View?, heightPx: Int) {
        val v = view ?: return
        val lp = v.layoutParams ?: return
        if (lp.height != heightPx) {
            lp.height = heightPx
            v.layoutParams = lp
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private fun dp(value: Float): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    companion object {
        private const val VOICE_LOCALE = "id-ID"
        private const val DELETE_INITIAL_DELAY_MS = 450L
        private const val DELETE_REPEAT_INTERVAL_MS = 70L
        private const val CURSOR_INITIAL_DELAY_MS = 380L
        private const val CURSOR_REPEAT_INTERVAL_MS = 80L
        private const val CAPS_LOCK_DOUBLE_TAP_MS = 350L
    }
}
