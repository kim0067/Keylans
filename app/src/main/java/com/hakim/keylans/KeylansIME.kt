package com.hakim.keylans

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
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
import androidx.core.widget.ImageViewCompat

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
        ACTIVITIES,
        SYMBOLS,
        EMOTICONS
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var clipboardManager: ClipboardManager
    private lateinit var clipboardHistory: ClipboardHistoryHelper
    private lateinit var prefs: KeylansPrefs
    private var palette: KeylansPalette = KeylansPalette.LIGHT
    private val undoHelper = TextUndoHelper()

    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener {
        captureCurrentClipboard()
    }

    // Root & Top Bar
    private var keyboardRoot: View? = null
    private var topBar: View? = null
    private var btnTopUndo: View? = null
    private var btnTopRedo: View? = null

    // Panels
    private var panelModeChoice: View? = null
    private var panelQwerty: View? = null
    private var panelSymbols: View? = null
    private var panelEmoji: View? = null
    private var panelTextEdit: View? = null
    private var panelVoice: View? = null
    private var panelClipboard: View? = null

    // Mode choice buttons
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
    private var btnSymbols: Button? = null
    private var btnSpace: Button? = null
    private var btnComma: Button? = null
    private var btnPeriod: Button? = null
    private var btnEnter: Button? = null
    private var btnDelete: View? = null
    private var ivDeleteIcon: ImageView? = null
    private var btnQuickVoice: View? = null

    // Symbols panel
    private var tvSymbolsTitle: TextView? = null
    private var tvSymbolsHint: TextView? = null
    private var tvSymbolsCommonLabel: TextView? = null
    private var tvSymbolsOptionalLabel: TextView? = null
    private var containerCommonSymbols: LinearLayout? = null
    private var sectionOptionalSymbols: View? = null
    private var containerOptionalSymbols: LinearLayout? = null
    private var btnSymbolsBackAbc: Button? = null
    private var btnSymbolsSpace: Button? = null
    private var btnSymbolsDelete: View? = null
    private var btnSymbolsEnter: Button? = null

    // Emoji panel
    private var containerEmojiGrid: LinearLayout? = null
    private var tabEmojiFaces: Button? = null
    private var tabEmojiHands: Button? = null
    private var tabEmojiHearts: Button? = null
    private var tabEmojiActivities: Button? = null
    private var tabEmojiSymbols: Button? = null
    private var tabEmojiEmoticons: Button? = null
    private var btnEmojiBackAbc: Button? = null
    private var btnEmojiSpace: Button? = null
    private var btnEmojiDelete: View? = null

    // Text Edit panel
    private var tvEditTitle: TextView? = null
    private var btnCloseTextEdit: Button? = null
    private var btnEditUp: Button? = null
    private var btnEditDown: Button? = null
    private var btnEditLeft: Button? = null
    private var btnEditRight: Button? = null
    private var btnEditSelectToggle: Button? = null
    private var btnEditSelectAll: Button? = null
    private var btnEditCopy: Button? = null
    private var btnEditCut: Button? = null
    private var btnEditPaste: Button? = null
    private var btnEditHome: Button? = null
    private var btnEditEnd: Button? = null
    private var btnEditDelete: View? = null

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
    private var btnVoiceDiscard: Button? = null
    private var btnBackModeVoice: View? = null
    private var btnVoiceDelete: View? = null

    // Clipboard controls
    private var tvClipboardTitle: TextView? = null
    private var containerClipboardItems: LinearLayout? = null
    private var tvClipboardEmpty: TextView? = null
    private var scrollClipboard: ScrollView? = null
    private var tvClipboardNotice: TextView? = null
    private var btnClipboardSelectMode: Button? = null
    private var btnClearClipboard: Button? = null
    private var btnCloseClipboard: Button? = null
    private var barClipboardConfirm: View? = null
    private var tvClipboardConfirmMsg: TextView? = null
    private var btnClipboardConfirmNo: Button? = null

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

    private val letterVariantsMap = mapOf(
        "q" to listOf("%", "‰"),
        "w" to listOf("^", "ˇ"),
        "e" to listOf("=", "€", "é", "è", "ê"),
        "r" to listOf("€", "®"),
        "t" to listOf("~", "™"),
        "y" to listOf("¥", "ý"),
        "u" to listOf("_", "ú", "ù", "û"),
        "i" to listOf("|", "í", "ì", "î"),
        "o" to listOf("{", "}", "°", "ó", "ò"),
        "p" to listOf("}", "{", "¶"),
        "a" to listOf("@", "á", "à", "â", "ã"),
        "s" to listOf("$", "§", "ß"),
        "d" to listOf("#", "†"),
        "f" to listOf("&", "ƒ"),
        "g" to listOf("(", "["),
        "h" to listOf(")", "]"),
        "j" to listOf("-", "–", "—"),
        "k" to listOf("+", "±"),
        "l" to listOf("£", "ł"),
        "z" to listOf("*", "×"),
        "x" to listOf("\"", "“", "”"),
        "c" to listOf("'", "‘", "’", "©"),
        "v" to listOf(":", "÷"),
        "b" to listOf(";", "\\"),
        "n" to listOf("!", "¡", "ñ"),
        "m" to listOf("?", "¿")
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
            "😀", "😃", "😄", "😁", "😆", "😅", "🤣",
            "😂", "🙂", "🙃", "😉", "😊", "😇", "🥰",
            "😍", "🤩", "😘", "😗", "😚", "😋", "😛",
            "😜", "🤪", "😝", "🤗", "🤭", "🤫", "🤔",
            "🤐", "🤨", "😐", "😑", "😶", "😏", "😒",
            "🙄", "😬", "😌", "😔", "😪", "🤤", "😴",
            "😷", "🤒", "🤕", "🤢", "🤧", "🥵", "🥶",
            "😵", "🥳", "😎", "🤓", "😕", "😟", "🙁",
            "😮", "😯", "😲", "😳", "🥺", "😢", "😭",
            "😱", "😖", "😞", "😓", "😩", "😫", "😡"
        ),
        EmojiCategory.HANDS to listOf(
            "🙏", "👍", "👎", "👏", "🙌", "🤝", "👋",
            "👌", "🤌", "🤏", "✌️", "🤞", "🤟", "🤘",
            "🤙", "👈", "👉", "👆", "👇", "☝️", "✋",
            "🤚", "🖐️", "🖖", "💪", "🤲", "🫶", "🫡",
            "✍️", "🫂", "👨‍👩‍👧‍👦", "👵", "👴", "👶", "🩺"
        ),
        EmojiCategory.HEARTS to listOf(
            "❤️", "🧡", "💛", "💚", "💙", "💜", "🤎",
            "🖤", "🤍", "💔", "❤️‍🔥", "💕", "💞", "💓",
            "💗", "💖", "💘", "💝", "💟", "🌹", "🌷",
            "🌸", "🌺", "🌻", "🌼", "💐", "🌿", "🍀",
            "✨", "⭐", "🌟", "💫", "🌈", "☀️", "🌙"
        ),
        EmojiCategory.ACTIVITIES to listOf(
            "☕", "🍵", "🥛", "💧", "🍚", "🍜", "🍞",
            "🍌", "🍎", "🍊", "🍇", "🍉", "🎂", "🍪",
            "🏠", "🛏️", "🪑", "🚗", "🏍️", "🚌", "✈️",
            "📞", "📱", "💊", "🩹", "🏥", "🕶️", "👓",
            "🎁", "🎉", "🎈", "🎊", "🛍️", "🛒", "💵",
            "💰", "💳", "⏰", "📅", "📍", "🌧️", "🔥"
        ),
        EmojiCategory.SYMBOLS to listOf(
            "✅", "☑️", "✔️", "❌", "❎", "⚠️", "🚫",
            "❗", "❕", "❓", "❔", "‼️", "⁉️", "💯",
            "🔔", "🔕", "💬", "📢", "🔊", "🔇", "ℹ️",
            "🔒", "🔓", "🔑", "🕌", "📿", "⛪", "🕊️",
            "🎵", "🎶", "📸", "📝", "🗑️", "➕", "➖"
        ),
        EmojiCategory.EMOTICONS to listOf(
            ":)", ":-)", ":D",
            ";)", ":P", ":(",
            ":'(", "xD", "O_O",
            "^_^", "T_T", "-_-",
            "=)", "=D", "B-)",
            "<3", "</3", ">:(",
            "o/", "\\o/", "(*^_^*)",
            "(^o^)", "(¬_¬)", "¯\\_(ツ)_/¯"
        )
    )

    override fun onCreate() {
        super.onCreate()
        prefs = KeylansPrefs(this)
        palette = KeylansPalette.resolve(this, prefs.themeMode)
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
        if (!restarting) {
            undoHelper.clear()
        }
        applyPreferences()
        updateSelectToggleUi()
        updateEnterKeyFromEditorInfo(info)
        updateShiftForCursor()
        updateKeyboardKeyLabels()
        updateUndoRedoAlpha()
        captureCurrentClipboard()
        showMode(KeyboardMode.CHOICE)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (prefs.themeMode == AppThemeMode.SYSTEM) {
            applyPreferences()
            updateKeyboardKeyLabels()
            updateSelectToggleUi()
        }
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
        keyboardRoot = root.findViewById(R.id.keyboardRoot)
        topBar = root.findViewById(R.id.topBar)
        btnTopUndo = root.findViewById(R.id.btnTopUndo)
        btnTopRedo = root.findViewById(R.id.btnTopRedo)

        panelModeChoice = root.findViewById(R.id.panelModeChoice)
        panelQwerty = root.findViewById(R.id.panelQwerty)
        panelSymbols = root.findViewById(R.id.panelSymbols)
        panelEmoji = root.findViewById(R.id.panelEmoji)
        panelTextEdit = root.findViewById(R.id.panelTextEdit)
        panelVoice = root.findViewById(R.id.panelVoice)
        panelClipboard = root.findViewById(R.id.panelClipboard)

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
        btnSymbols = root.findViewById(R.id.btnSymbols)
        btnSpace = root.findViewById(R.id.btnSpace)
        btnComma = root.findViewById(R.id.btnComma)
        btnPeriod = root.findViewById(R.id.btnPeriod)
        btnEnter = root.findViewById(R.id.btnEnter)
        btnDelete = root.findViewById(R.id.btnDelete)
        ivDeleteIcon = root.findViewById(R.id.ivDeleteIcon)
        btnQuickVoice = root.findViewById(R.id.btnQuickVoice)

        tvSymbolsTitle = root.findViewById(R.id.tvSymbolsTitle)
        tvSymbolsHint = root.findViewById(R.id.tvSymbolsHint)
        tvSymbolsCommonLabel = root.findViewById(R.id.tvSymbolsCommonLabel)
        tvSymbolsOptionalLabel = root.findViewById(R.id.tvSymbolsOptionalLabel)
        containerCommonSymbols = root.findViewById(R.id.containerCommonSymbols)
        sectionOptionalSymbols = root.findViewById(R.id.sectionOptionalSymbols)
        containerOptionalSymbols = root.findViewById(R.id.containerOptionalSymbols)
        btnSymbolsBackAbc = root.findViewById(R.id.btnSymbolsBackAbc)
        btnSymbolsSpace = root.findViewById(R.id.btnSymbolsSpace)
        btnSymbolsDelete = root.findViewById(R.id.btnSymbolsDelete)
        btnSymbolsEnter = root.findViewById(R.id.btnSymbolsEnter)

        containerEmojiGrid = root.findViewById(R.id.containerEmojiGrid)
        tabEmojiFaces = root.findViewById(R.id.tabEmojiFaces)
        tabEmojiHands = root.findViewById(R.id.tabEmojiHands)
        tabEmojiHearts = root.findViewById(R.id.tabEmojiHearts)
        tabEmojiActivities = root.findViewById(R.id.tabEmojiActivities)
        tabEmojiSymbols = root.findViewById(R.id.tabEmojiSymbols)
        tabEmojiEmoticons = root.findViewById(R.id.tabEmojiEmoticons)
        btnEmojiBackAbc = root.findViewById(R.id.btnEmojiBackAbc)
        btnEmojiSpace = root.findViewById(R.id.btnEmojiSpace)
        btnEmojiDelete = root.findViewById(R.id.btnEmojiDelete)

        tvEditTitle = root.findViewById(R.id.tvEditTitle)
        btnCloseTextEdit = root.findViewById(R.id.btnCloseTextEdit)
        btnEditUp = root.findViewById(R.id.btnEditUp)
        btnEditDown = root.findViewById(R.id.btnEditDown)
        btnEditLeft = root.findViewById(R.id.btnEditLeft)
        btnEditRight = root.findViewById(R.id.btnEditRight)
        btnEditSelectToggle = root.findViewById(R.id.btnEditSelectToggle)
        btnEditSelectAll = root.findViewById(R.id.btnEditSelectAll)
        btnEditCopy = root.findViewById(R.id.btnEditCopy)
        btnEditCut = root.findViewById(R.id.btnEditCut)
        btnEditPaste = root.findViewById(R.id.btnEditPaste)
        btnEditHome = root.findViewById(R.id.btnEditHome)
        btnEditEnd = root.findViewById(R.id.btnEditEnd)
        btnEditDelete = root.findViewById(R.id.btnEditDelete)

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
        btnVoiceDiscard = root.findViewById(R.id.btnVoiceDiscard)
        btnBackModeVoice = root.findViewById(R.id.btnBackModeVoice)
        btnVoiceDelete = root.findViewById(R.id.btnVoiceDelete)

        tvClipboardTitle = root.findViewById(R.id.tvClipboardTitle)
        containerClipboardItems = root.findViewById(R.id.containerClipboardItems)
        tvClipboardEmpty = root.findViewById(R.id.tvClipboardEmpty)
        scrollClipboard = root.findViewById(R.id.scrollClipboard)
        tvClipboardNotice = root.findViewById(R.id.tvClipboardNotice)
        btnClipboardSelectMode = root.findViewById(R.id.btnClipboardSelectMode)
        btnClearClipboard = root.findViewById(R.id.btnClearClipboard)
        btnCloseClipboard = root.findViewById(R.id.btnCloseClipboard)
        barClipboardConfirm = root.findViewById(R.id.barClipboardConfirm)
        tvClipboardConfirmMsg = root.findViewById(R.id.tvClipboardConfirmMsg)
        btnClipboardConfirmNo = root.findViewById(R.id.btnClipboardConfirmNo)
    }

    private fun applyPreferences() {
        palette = KeylansPalette.resolve(this, prefs.themeMode)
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

        applyThemePalette()
    }

    private fun applyThemePalette() {
        val p = palette
        val keyRadius = dp(8f).toFloat()
        val cardRadius = dp(10f).toFloat()
        val stroke = dp(1.5f).coerceAtLeast(1)

        keyboardRoot?.setBackgroundColor(p.keyboardBg)
        topBar?.setBackgroundColor(p.topBarBg)

        // Normal key helper
        fun styleNormalKey(btn: Button?) {
            btn ?: return
            btn.background = p.makeButtonDrawable(p.keyBg, p.keyPressed, p.keyBorder, keyRadius, stroke)
            btn.setTextColor(p.textPrimary)
        }

        fun styleModeKey(view: View?) {
            view ?: return
            view.background = p.makeButtonDrawable(p.modeKeyBg, p.modeKeyPressed, p.modeKeyBorder, keyRadius, stroke)
            if (view is Button) view.setTextColor(Color.WHITE)
        }

        fun styleActionKey(btn: Button?) {
            btn ?: return
            btn.background = p.makeButtonDrawable(p.actionBg, p.actionPressed, p.actionBorder, keyRadius, stroke)
            btn.setTextColor(Color.WHITE)
        }

        fun styleDeleteKey(view: View?) {
            view ?: return
            view.background = p.makeButtonDrawable(p.deleteBg, p.deletePressed, p.deleteBorder, keyRadius, stroke)
            val icon = (view as? LinearLayout)?.getChildAt(0) as? ImageView
            icon?.let { ImageViewCompat.setImageTintList(it, ColorStateList.valueOf(p.deleteTint)) }
            val label = (view as? LinearLayout)?.getChildAt(1) as? TextView
            label?.setTextColor(p.deleteTint)
        }

        // QWERTY & Numbers
        letterButtons.forEach { styleNormalKey(it) }
        qwertyNumberButtons.forEach { styleNormalKey(it) }
        symbolsNumberButtons.forEach { styleNormalKey(it) }
        styleNormalKey(btnComma)
        styleNormalKey(btnPeriod)
        styleNormalKey(btnSpace)
        styleModeKey(btnSymbols)
        styleActionKey(btnEnter)
        styleDeleteKey(btnDelete)
        ivDeleteIcon?.let { ImageViewCompat.setImageTintList(it, ColorStateList.valueOf(p.deleteTint)) }
        btnQuickVoice?.background = p.makeButtonDrawable(p.voiceBg, p.voicePressed, p.voiceBorder, keyRadius, stroke)

        // Symbols panel
        tvSymbolsTitle?.setTextColor(p.textPrimary)
        tvSymbolsHint?.setTextColor(p.textSecondary)
        tvSymbolsCommonLabel?.setTextColor(p.textSecondary)
        tvSymbolsOptionalLabel?.setTextColor(p.textSecondary)
        styleModeKey(btnSymbolsBackAbc)
        styleNormalKey(btnSymbolsSpace)
        styleDeleteKey(btnSymbolsDelete)
        styleActionKey(btnSymbolsEnter)
        populateSymbolGrid(containerCommonSymbols, commonSymbols, largeCommon = true)
        populateSymbolGrid(containerOptionalSymbols, optionalSymbols, largeCommon = false)

        // Emoji panel
        styleModeKey(btnEmojiBackAbc)
        styleNormalKey(btnEmojiSpace)
        styleDeleteKey(btnEmojiDelete)
        if (currentMode == KeyboardMode.EMOJI) {
            renderEmojiCategory(currentEmojiCategory)
        } else {
            updateEmojiTabStyles(currentEmojiCategory)
        }

        // Text Edit panel
        tvEditTitle?.setTextColor(p.textPrimary)
        styleModeKey(btnCloseTextEdit)
        listOf(
            btnEditUp, btnEditDown, btnEditLeft, btnEditRight,
            btnEditSelectAll, btnEditCopy, btnEditCut, btnEditPaste,
            btnEditHome, btnEditEnd
        ).forEach { styleNormalKey(it) }
        styleDeleteKey(btnEditDelete)
        updateSelectToggleUi()

        // Voice panel
        tvVoiceStatus?.setTextColor(p.textPrimary)
        tvVoiceHint?.setTextColor(p.textSecondary)
        cardVoicePreview?.background = p.makeCardDrawable(p.previewCardBg, p.voiceBg, cardRadius, dp(2))
        tvVoicePreviewText?.setTextColor(p.textPrimary)
        tvVoicePreviewRaw?.setTextColor(p.textSecondary)
        styleNormalKey(btnVoiceInsertRaw)
        styleDeleteKey(btnVoiceDiscard)
        btnVoiceDiscard?.setTextColor(p.deleteTint)
        styleModeKey(btnBackModeVoice)
        styleDeleteKey(btnVoiceDelete)
        if (isListening) setVoiceUiListening() else resetVoiceUiIdle()

        // Clipboard panel
        tvClipboardTitle?.setTextColor(p.textPrimary)
        tvClipboardEmpty?.setTextColor(p.textSecondary)
        styleNormalKey(btnClipboardSelectMode)
        styleModeKey(btnCloseClipboard)
        tvClipboardNotice?.background = p.makeCardDrawable(p.noticeBg, p.capsBg, dp(6f).toFloat(), 1)
        tvClipboardNotice?.setTextColor(p.noticeText)
        barClipboardConfirm?.background = p.makeCardDrawable(p.deleteBg, p.deleteBorder, keyRadius, stroke)
        tvClipboardConfirmMsg?.setTextColor(p.deleteTint)
        styleNormalKey(btnClipboardConfirmNo)
        if (currentMode == KeyboardMode.CLIPBOARD) {
            renderClipboardList()
        }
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
        setupNumberButtons(qwertyNumberButtons)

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
                val variants = letterVariantsMap[baseLetter] ?: return@setOnLongClickListener false
                triggerHaptic(v)
                if (prefs.showLongPressPreview) {
                    showVariantPopup(v, variants)
                } else {
                    commitTextWithUndo(variants.first())
                }
                true
            }
        }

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

        btnSymbols?.setOnClickListener { v ->
            triggerHaptic(v)
            showMode(KeyboardMode.SYMBOLS)
        }

        btnComma?.setOnClickListener { v ->
            triggerHaptic(v)
            commitTextWithUndo(",")
        }

        btnSpace?.setOnClickListener { v ->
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

        btnQuickVoice?.setOnClickListener { v ->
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
                if (prefs.showLongPressPreview) {
                    showVariantPopup(v, variants)
                } else {
                    commitTextWithUndo(variants.first())
                }
                true
            }
        }
    }

    private fun showVariantPopup(anchor: View, variants: List<String>) {
        dismissVariantPopup()
        val p = palette
        val popupView = LayoutInflater.from(this).inflate(R.layout.popup_variants, null)
        val container = popupView.findViewById<LinearLayout>(R.id.popupVariantContainer)
        container.background = p.makeCardDrawable(p.popupBg, p.popupBorder, dp(10f).toFloat(), dp(1.5f).coerceAtLeast(1))

        val btnSize = dp(44)
        variants.forEachIndexed { idx, symbol ->
            val tv = TextView(this).apply {
                text = symbol
                textSize = 21f
                setTextColor(Color.WHITE)
                setTypeface(null, android.graphics.Typeface.BOLD)
                gravity = Gravity.CENTER
                includeFontPadding = false
                background = if (idx == 0) {
                    p.makeCardDrawable(p.popupHighlightBg, p.popupHighlightBg, dp(8f).toFloat(), 0)
                } else {
                    p.makeButtonDrawable(Color.TRANSPARENT, p.topBarPressed, Color.TRANSPARENT, dp(8f).toFloat(), 0)
                }
                layoutParams = LinearLayout.LayoutParams(btnSize, btnSize).apply {
                    marginEnd = if (idx < variants.lastIndex) dp(3) else 0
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
            elevation = 10f
        }
        variantPopup = popup

        val loc = IntArray(2)
        anchor.getLocationInWindow(loc)
        val screenW = resources.displayMetrics.widthPixels
        var x = loc[0] + (anchor.width - popupW) / 2
        if (x < dp(6)) x = dp(6)
        if (x + popupW > screenW - dp(6)) x = screenW - popupW - dp(6)
        val y = (loc[1] - popupH - dp(8)).coerceAtLeast(dp(4))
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

        btnSymbolsBackAbc?.setOnClickListener { v ->
            triggerHaptic(v)
            showMode(KeyboardMode.QWERTY)
        }
        btnSymbolsSpace?.setOnClickListener { v ->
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
        val p = palette
        val radius = dp(8f).toFloat()
        val stroke = dp(1.5f).coerceAtLeast(1)
        container.removeAllViews()
        val columns = 4

        for (rowItems in items.chunked(columns)) {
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
                    background = p.makeButtonDrawable(p.keyBg, p.keyPressed, p.keyBorder, radius, stroke)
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
                    setTextColor(p.textPrimary)
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    includeFontPadding = false
                }

                val tvName = TextView(this).apply {
                    text = label
                    textSize = 9.5f
                    setTextColor(p.textSecondary)
                    gravity = Gravity.CENTER
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    includeFontPadding = false
                }

                cell.addView(tvSym)
                cell.addView(tvName)
                rowLayout.addView(cell)
            }

            repeat(columns - rowItems.size) {
                rowLayout.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                        marginStart = dp(2)
                        marginEnd = dp(2)
                    }
                })
            }
            container.addView(rowLayout)
        }
    }

    private fun setupEmojiPanel(root: View) {
        tabEmojiFaces?.setOnClickListener { v -> triggerHaptic(v); renderEmojiCategory(EmojiCategory.FACES) }
        tabEmojiHands?.setOnClickListener { v -> triggerHaptic(v); renderEmojiCategory(EmojiCategory.HANDS) }
        tabEmojiHearts?.setOnClickListener { v -> triggerHaptic(v); renderEmojiCategory(EmojiCategory.HEARTS) }
        tabEmojiActivities?.setOnClickListener { v -> triggerHaptic(v); renderEmojiCategory(EmojiCategory.ACTIVITIES) }
        tabEmojiSymbols?.setOnClickListener { v -> triggerHaptic(v); renderEmojiCategory(EmojiCategory.SYMBOLS) }
        tabEmojiEmoticons?.setOnClickListener { v -> triggerHaptic(v); renderEmojiCategory(EmojiCategory.EMOTICONS) }

        btnEmojiBackAbc?.setOnClickListener { v ->
            triggerHaptic(v)
            showMode(KeyboardMode.QWERTY)
        }
        btnEmojiSpace?.setOnClickListener { v ->
            triggerHaptic(v)
            commitTextWithUndo(" ")
        }
        attachRepeatDelete(root.findViewById(R.id.btnEmojiDelete))
    }

    private fun updateEmojiTabStyles(category: EmojiCategory) {
        val p = palette
        val radius = dp(8f).toFloat()
        val stroke = dp(1.5f).coerceAtLeast(1)
        val tabPairs = listOf(
            tabEmojiFaces to EmojiCategory.FACES,
            tabEmojiHands to EmojiCategory.HANDS,
            tabEmojiHearts to EmojiCategory.HEARTS,
            tabEmojiActivities to EmojiCategory.ACTIVITIES,
            tabEmojiSymbols to EmojiCategory.SYMBOLS,
            tabEmojiEmoticons to EmojiCategory.EMOTICONS
        )
        for ((tab, cat) in tabPairs) {
            tab ?: continue
            val active = cat == category
            tab.background = if (active) {
                p.makeCardDrawable(p.actionBg, p.actionBorder, radius, stroke)
            } else {
                p.makeCardDrawable(p.keyBg, p.keyBorder, radius, stroke)
            }
            tab.setTextColor(if (active) Color.WHITE else p.textPrimary)
        }
    }

    private fun renderEmojiCategory(category: EmojiCategory) {
        currentEmojiCategory = category
        updateEmojiTabStyles(category)

        val container = containerEmojiGrid ?: return
        container.removeAllViews()
        val p = palette
        val radius = dp(8f).toFloat()
        val stroke = dp(1f).coerceAtLeast(1)
        val items = emojiMap[category].orEmpty()
        val isEmoticon = category == EmojiCategory.EMOTICONS
        val columns = if (isEmoticon) 3 else 7

        for (rowItems in items.chunked(columns)) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(if (isEmoticon) 44 else 44)
                ).apply {
                    bottomMargin = dp(4)
                }
            }
            for (emoji in rowItems) {
                val tv = TextView(this).apply {
                    text = emoji
                    textSize = if (isEmoticon) 15f else 23f
                    setTextColor(p.textPrimary)
                    if (isEmoticon) {
                        setTypeface(null, android.graphics.Typeface.BOLD)
                    }
                    gravity = Gravity.CENTER
                    maxLines = 1
                    includeFontPadding = false
                    isClickable = true
                    isFocusable = true
                    background = p.makeButtonDrawable(p.keyBg, p.keyPressed, p.keyBorder, radius, stroke)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                        marginStart = dp(2f)
                        marginEnd = dp(2f)
                    }
                    setOnClickListener { v ->
                        triggerHaptic(v)
                        commitTextWithUndo(emoji)
                    }
                }
                rowLayout.addView(tv)
            }
            repeat(columns - rowItems.size) {
                rowLayout.addView(View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                })
            }
            container.addView(rowLayout)
        }
    }

    private fun setupTextEditPanel(root: View) {
        btnCloseTextEdit?.setOnClickListener { v ->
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

        btnEditSelectAll?.setOnClickListener { v ->
            triggerHaptic(v)
            currentInputConnection?.performContextMenuAction(android.R.id.selectAll)
        }
        btnEditCopy?.setOnClickListener { v ->
            triggerHaptic(v)
            currentInputConnection?.performContextMenuAction(android.R.id.copy)
            captureCurrentClipboard()
        }
        btnEditCut?.setOnClickListener { v ->
            triggerHaptic(v)
            currentInputConnection?.performContextMenuAction(android.R.id.cut)
            captureCurrentClipboard()
        }
        btnEditPaste?.setOnClickListener { v ->
            triggerHaptic(v)
            currentInputConnection?.performContextMenuAction(android.R.id.paste)
        }
        btnEditHome?.setOnClickListener { v ->
            triggerHaptic(v)
            sendCursorKey(KeyEvent.KEYCODE_MOVE_HOME)
        }
        btnEditEnd?.setOnClickListener { v ->
            triggerHaptic(v)
            sendCursorKey(KeyEvent.KEYCODE_MOVE_END)
        }
        attachRepeatDelete(root.findViewById(R.id.btnEditDelete))
    }

    private fun updateSelectToggleUi() {
        val p = palette
        val radius = dp(8f).toFloat()
        val stroke = dp(1.5f).coerceAtLeast(1)
        btnEditSelectToggle?.let { btn ->
            if (isEditSelecting) {
                btn.setText(R.string.edit_select_on)
                btn.background = p.makeButtonDrawable(p.actionBg, p.actionPressed, p.actionBorder, radius, stroke)
            } else {
                btn.setText(R.string.edit_select_toggle)
                btn.background = p.makeButtonDrawable(p.modeKeyBg, p.modeKeyPressed, p.modeKeyBorder, radius, stroke)
            }
            btn.setTextColor(Color.WHITE)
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

        btnVoiceDiscard?.setOnClickListener { v ->
            triggerHaptic(v)
            hideVoicePreview()
        }

        btnBackModeVoice?.setOnClickListener { v ->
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

        btnClipboardConfirmNo?.setOnClickListener { v ->
            triggerHaptic(v)
            hideClipboardConfirm()
        }

        root.findViewById<View>(R.id.btnClipboardConfirmYes).setOnClickListener { v ->
            triggerHaptic(v)
            val action = pendingClipboardConfirmAction
            hideClipboardConfirm()
            action?.invoke()
        }

        btnCloseClipboard?.setOnClickListener { v ->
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
        val p = palette
        val radius = dp(8f).toFloat()
        val stroke = dp(1.5f).coerceAtLeast(1)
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
                    shiftButton.background = p.makeButtonDrawable(p.modeKeyBg, p.modeKeyPressed, p.modeKeyBorder, radius, stroke)
                }
                ShiftState.SINGLE_UPPER -> {
                    shiftButton.text = "⇧"
                    shiftButton.contentDescription = getString(R.string.key_shift)
                    shiftButton.background = p.makeButtonDrawable(p.actionBg, p.actionPressed, p.actionBorder, radius, stroke)
                }
                ShiftState.CAPS_LOCK -> {
                    shiftButton.text = "⇪"
                    shiftButton.contentDescription = getString(R.string.key_capslock_on)
                    shiftButton.background = p.makeButtonDrawable(p.capsBg, p.capsPressed, p.capsBorder, radius, stroke)
                }
            }
            shiftButton.setTextColor(Color.WHITE)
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
        val p = palette
        val radius = dp(8f).toFloat()
        val stroke = dp(1.5f).coerceAtLeast(1)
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
            row.background = p.makeButtonDrawable(p.keyBg, p.keyPressed, p.keyBorder, radius, stroke)

            val checkBox = row.findViewById<CheckBox>(R.id.cbClipboardSelect)
            val tvPinBadge = row.findViewById<TextView>(R.id.tvPinBadge)
            val tvText = row.findViewById<TextView>(R.id.tvClipboardItem)
            val btnPin = row.findViewById<ImageButton>(R.id.btnPinClipboardItem)

            tvText.text = item.text
            tvText.setTextColor(p.textPrimary)
            tvPinBadge.visibility = if (item.pinned) View.VISIBLE else View.GONE
            btnPin.setImageResource(if (item.pinned) R.drawable.ic_pin else R.drawable.ic_pin_outline)
            checkBox.buttonTintList = ColorStateList.valueOf(if (p.isDark) Color.parseColor("#60A5FA") else p.actionBg)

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

    // --- VOICE TO TEXT ---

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
                // Abaikan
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
            // Abaikan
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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val VOICE_LOCALE = "id-ID"
        private const val DELETE_INITIAL_DELAY_MS = 450L
        private const val DELETE_REPEAT_INTERVAL_MS = 70L
        private const val CURSOR_INITIAL_DELAY_MS = 380L
        private const val CURSOR_REPEAT_INTERVAL_MS = 80L
        private const val CAPS_LOCK_DOUBLE_TAP_MS = 350L
    }
}
