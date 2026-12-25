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
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.InputType
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat

class KeylansIME : InputMethodService() {

    private enum class KeyboardMode {
        CHOICE,
        QWERTY,
        VOICE,
        CLIPBOARD
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var clipboardManager: ClipboardManager
    private lateinit var clipboardHistory: ClipboardHistoryHelper

    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener {
        captureCurrentClipboard()
    }

    // Panels
    private var panelModeChoice: View? = null
    private var panelQwerty: View? = null
    private var panelVoice: View? = null
    private var panelClipboard: View? = null

    // QWERTY controls
    private var letterButtons: List<Button> = emptyList()
    private var btnShift: Button? = null
    private var btnSymbols: Button? = null
    private var btnEnter: Button? = null

    // Voice controls
    private var tvVoiceStatus: TextView? = null
    private var tvVoiceBtnLabel: TextView? = null
    private var tvVoiceHint: TextView? = null
    private var btnVoiceToggle: View? = null
    private var ivVoiceIcon: ImageView? = null

    // Clipboard controls
    private var containerClipboardItems: LinearLayout? = null
    private var tvClipboardEmpty: TextView? = null
    private var scrollClipboard: ScrollView? = null

    // State
    private var currentMode = KeyboardMode.CHOICE
    private var lastNonClipboardMode = KeyboardMode.CHOICE
    private var isShiftOn = true
    private var isSymbolsMode = false
    private var isListening = false
    private var currentImeAction = EditorInfo.IME_ACTION_NONE
    private var isMultiLineField = false
    private var speechRecognizer: SpeechRecognizer? = null

    // Repeat delete runnable
    private val deleteRepeatRunnable = object : Runnable {
        override fun run() {
            deleteOneCharacter()
            mainHandler.postDelayed(this, DELETE_REPEAT_INTERVAL_MS)
        }
    }

    private val row1Letters = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
    private val row2Letters = listOf("a", "s", "d", "f", "g", "h", "j", "k", "l")
    private val row3Letters = listOf("z", "x", "c", "v", "b", "n", "m")
    private val allLetters = row1Letters + row2Letters + row3Letters

    private val allSymbols = listOf(
        "1", "2", "3", "4", "5", "6", "7", "8", "9", "0",
        "@", ",", "_", "%", "&", "-", "+", "(", ")",
        "!", "\"", "'", ":", ";", "/", "?"
    )

    override fun onCreate() {
        super.onCreate()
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
        setupVoicePanel(view)
        setupClipboardPanel(view)
        updateKeyboardKeyLabels()
        showMode(KeyboardMode.CHOICE)
        return view
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        stopVoiceRecognition()
        isSymbolsMode = false
        updateEnterKeyFromEditorInfo(info)
        updateShiftForCursor()
        updateKeyboardKeyLabels()
        captureCurrentClipboard()
        showMode(KeyboardMode.CHOICE)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        mainHandler.removeCallbacks(deleteRepeatRunnable)
        stopVoiceRecognition()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(deleteRepeatRunnable)
        try {
            clipboardManager.removePrimaryClipChangedListener(clipboardListener)
        } catch (_: Exception) {
            // Aman diabaikan jika listener sudah dilepas sistem
        }
        destroySpeechRecognizer()
        super.onDestroy()
    }

    private fun bindViews(root: View) {
        panelModeChoice = root.findViewById(R.id.panelModeChoice)
        panelQwerty = root.findViewById(R.id.panelQwerty)
        panelVoice = root.findViewById(R.id.panelVoice)
        panelClipboard = root.findViewById(R.id.panelClipboard)

        val keyIds = listOf(
            R.id.keyQ, R.id.keyW, R.id.keyE, R.id.keyR, R.id.keyT,
            R.id.keyY, R.id.keyU, R.id.keyI, R.id.keyO, R.id.keyP,
            R.id.keyA, R.id.keyS, R.id.keyD, R.id.keyF, R.id.keyG,
            R.id.keyH, R.id.keyJ, R.id.keyK, R.id.keyL,
            R.id.keyZ, R.id.keyX, R.id.keyC, R.id.keyV, R.id.keyB,
            R.id.keyN, R.id.keyM
        )
        letterButtons = keyIds.map { root.findViewById(it) }

        btnShift = root.findViewById(R.id.btnShift)
        btnSymbols = root.findViewById(R.id.btnSymbols)
        btnEnter = root.findViewById(R.id.btnEnter)

        tvVoiceStatus = root.findViewById(R.id.tvVoiceStatus)
        tvVoiceBtnLabel = root.findViewById(R.id.tvVoiceBtnLabel)
        tvVoiceHint = root.findViewById(R.id.tvVoiceHint)
        btnVoiceToggle = root.findViewById(R.id.btnVoiceToggle)
        ivVoiceIcon = root.findViewById(R.id.ivVoiceIcon)

        containerClipboardItems = root.findViewById(R.id.containerClipboardItems)
        tvClipboardEmpty = root.findViewById(R.id.tvClipboardEmpty)
        scrollClipboard = root.findViewById(R.id.scrollClipboard)
    }

    private fun setupTopBar(root: View) {
        root.findViewById<View>(R.id.btnTopClipboard).setOnClickListener {
            if (currentMode == KeyboardMode.CLIPBOARD) {
                showMode(lastNonClipboardMode)
            } else {
                stopVoiceRecognition()
                captureCurrentClipboard()
                renderClipboardList()
                showMode(KeyboardMode.CLIPBOARD)
            }
        }

        root.findViewById<View>(R.id.btnTopSettings).setOnClickListener {
            stopVoiceRecognition()
            openMainActivity(requestMic = false)
        }
    }

    private fun setupModeChoice(root: View) {
        root.findViewById<View>(R.id.btnModeType).setOnClickListener {
            isSymbolsMode = false
            updateShiftForCursor()
            updateKeyboardKeyLabels()
            showMode(KeyboardMode.QWERTY)
        }

        root.findViewById<View>(R.id.btnModeVoice).setOnClickListener {
            if (!hasMicPermission()) {
                openMainActivity(requestMic = true)
                return@setOnClickListener
            }
            resetVoiceUiIdle()
            showMode(KeyboardMode.VOICE)
        }
    }

    private fun setupQwertyKeys(root: View) {
        letterButtons.forEachIndexed { index, button ->
            button.setOnClickListener {
                val charToInsert = if (isSymbolsMode) {
                    allSymbols[index]
                } else {
                    val base = allLetters[index]
                    if (isShiftOn) base.uppercase() else base
                }
                currentInputConnection?.commitText(charToInsert, 1)

                if (!isSymbolsMode && isShiftOn) {
                    isShiftOn = false
                    updateKeyboardKeyLabels()
                }
            }
        }

        btnShift?.setOnClickListener {
            if (isSymbolsMode) {
                isSymbolsMode = false
                isShiftOn = true
            } else {
                isShiftOn = !isShiftOn
            }
            updateKeyboardKeyLabels()
        }

        btnSymbols?.setOnClickListener {
            isSymbolsMode = !isSymbolsMode
            updateKeyboardKeyLabels()
        }

        root.findViewById<View>(R.id.btnSpace).setOnClickListener {
            currentInputConnection?.commitText(" ", 1)
        }

        root.findViewById<View>(R.id.btnPeriod).setOnClickListener {
            currentInputConnection?.commitText(".", 1)
            if (!isSymbolsMode) {
                isShiftOn = true
                updateKeyboardKeyLabels()
            }
        }

        btnEnter?.setOnClickListener {
            handleEnterAction()
        }

        root.findViewById<View>(R.id.btnBackModeQwerty).setOnClickListener {
            showMode(KeyboardMode.CHOICE)
        }

        attachRepeatDelete(root.findViewById(R.id.btnDelete))
    }

    private fun setupVoicePanel(root: View) {
        btnVoiceToggle?.setOnClickListener {
            if (!hasMicPermission()) {
                stopVoiceRecognition()
                openMainActivity(requestMic = true)
                return@setOnClickListener
            }

            if (isListening) {
                stopVoiceRecognition()
            } else {
                startVoiceRecognition()
            }
        }

        root.findViewById<View>(R.id.btnBackModeVoice).setOnClickListener {
            stopVoiceRecognition()
            showMode(KeyboardMode.CHOICE)
        }

        attachRepeatDelete(root.findViewById(R.id.btnVoiceDelete))
    }

    private fun setupClipboardPanel(root: View) {
        root.findViewById<View>(R.id.btnCloseClipboard).setOnClickListener {
            showMode(lastNonClipboardMode)
        }

        root.findViewById<View>(R.id.btnClearClipboard).setOnClickListener {
            clipboardHistory.clear()
            renderClipboardList()
        }
    }

    private fun showMode(mode: KeyboardMode) {
        if (mode != KeyboardMode.CLIPBOARD) {
            lastNonClipboardMode = mode
        }
        currentMode = mode
        panelModeChoice?.visibility = if (mode == KeyboardMode.CHOICE) View.VISIBLE else View.GONE
        panelQwerty?.visibility = if (mode == KeyboardMode.QWERTY) View.VISIBLE else View.GONE
        panelVoice?.visibility = if (mode == KeyboardMode.VOICE) View.VISIBLE else View.GONE
        panelClipboard?.visibility = if (mode == KeyboardMode.CLIPBOARD) View.VISIBLE else View.GONE
    }

    private fun updateKeyboardKeyLabels() {
        letterButtons.forEachIndexed { index, button ->
            button.text = if (isSymbolsMode) {
                allSymbols[index]
            } else {
                val base = allLetters[index]
                if (isShiftOn) base.uppercase() else base.lowercase()
            }
        }

        btnSymbols?.setText(if (isSymbolsMode) R.string.key_letters else R.string.key_symbols)
        btnShift?.let { shiftButton ->
            if (isSymbolsMode) {
                shiftButton.text = "ABC"
                shiftButton.textSize = 14f
                shiftButton.setBackgroundResource(R.drawable.bg_key_mode)
            } else {
                shiftButton.text = "⇧"
                shiftButton.textSize = 26f
                shiftButton.setBackgroundResource(
                    if (isShiftOn) R.drawable.bg_key_action else R.drawable.bg_key_mode
                )
            }
        }
    }

    private fun updateEnterKeyFromEditorInfo(info: EditorInfo?) {
        if (info == null) {
            currentImeAction = EditorInfo.IME_ACTION_NONE
            isMultiLineField = false
            btnEnter?.setText(R.string.key_enter_default)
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
                ic.commitText("\n", 1)
            }
        } else {
            ic.commitText("\n", 1)
        }
    }

    private fun updateShiftForCursor() {
        val ic = currentInputConnection ?: run {
            isShiftOn = true
            return
        }
        val textBefore = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
        isShiftOn = textBefore.isEmpty() || textBefore.endsWith("\n") || textBefore.endsWith(". ")
    }

    private fun attachRepeatDelete(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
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
            ic.commitText("", 1)
        } else {
            val deleted = ic.deleteSurroundingText(1, 0)
            if (!deleted) {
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
            // Beberapa ROM membatasi akses clipboard di kondisi tertentu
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
        for (text in items) {
            val itemView = inflater.inflate(R.layout.item_clipboard, container, false) as TextView
            itemView.text = text
            itemView.setOnClickListener {
                currentInputConnection?.commitText(text, 1)
                showMode(lastNonClipboardMode)
            }
            container.addView(itemView)
        }
    }

    // --- VOICE TO TEXT (SpeechRecognizer id-ID) ---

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
        ic.commitText(finalText, 1)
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
                val spoken = matches?.firstOrNull().orEmpty().trim()
                if (spoken.isNotEmpty()) {
                    commitSpokenText(spoken)
                    tvVoiceHint?.text = getString(R.string.voice_last_result, spoken)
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

    companion object {
        private const val VOICE_LOCALE = "id-ID"
        private const val DELETE_INITIAL_DELAY_MS = 450L
        private const val DELETE_REPEAT_INTERVAL_MS = 70L
    }
}
