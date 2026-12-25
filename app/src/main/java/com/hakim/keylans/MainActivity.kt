package com.hakim.keylans

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var tvMicNoticeBanner: TextView
    private lateinit var tvStatusStep1: TextView
    private lateinit var tvStatusStep2: TextView
    private lateinit var tvStatusStep3: TextView
    private lateinit var btnStep3Mic: Button
    private lateinit var etTestKeyboard: EditText

    private val requestMicPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        updateStatusBadges()
        if (granted) {
            tvMicNoticeBanner.visibility = View.GONE
            Toast.makeText(this, R.string.mic_granted_toast, Toast.LENGTH_LONG).show()
        } else {
            Toast.makeText(this, R.string.mic_denied_toast, Toast.LENGTH_LONG).show()
            updateMicButtonLabelIfPermanentlyDenied()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvMicNoticeBanner = findViewById(R.id.tvMicNoticeBanner)
        tvStatusStep1 = findViewById(R.id.tvStatusStep1)
        tvStatusStep2 = findViewById(R.id.tvStatusStep2)
        tvStatusStep3 = findViewById(R.id.tvStatusStep3)
        btnStep3Mic = findViewById(R.id.btnStep3Mic)
        etTestKeyboard = findViewById(R.id.etTestKeyboard)

        findViewById<Button>(R.id.btnStep1Enable).setOnClickListener {
            openInputMethodSettings()
        }

        findViewById<Button>(R.id.btnStep2Select).setOnClickListener {
            showInputMethodPicker()
        }

        btnStep3Mic.setOnClickListener {
            handleMicPermissionClick()
        }

        findViewById<Button>(R.id.btnClearTest).setOnClickListener {
            etTestKeyboard.text.clear()
        }

        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        updateStatusBadges()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            // Segarkan status setelah dialog pilih keyboard ditutup
            updateStatusBadges()
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val requestedMic = intent?.getBooleanExtra(EXTRA_REQUEST_MIC, false) == true
        if (requestedMic && !hasMicPermission()) {
            tvMicNoticeBanner.visibility = View.VISIBLE
            showMicRationaleDialog()
        } else {
            tvMicNoticeBanner.visibility = View.GONE
        }
    }

    private fun openInputMethodSettings() {
        try {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun showInputMethodPicker() {
        try {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        } catch (_: Exception) {
            Toast.makeText(this, R.string.ime_picker_error, Toast.LENGTH_LONG).show()
        }
    }

    private fun handleMicPermissionClick() {
        if (hasMicPermission()) {
            Toast.makeText(this, R.string.mic_granted_toast, Toast.LENGTH_SHORT).show()
            updateStatusBadges()
            return
        }

        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val alreadyAsked = prefs.getBoolean(KEY_MIC_ASKED, false)
        val shouldShowRationale = shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)

        when {
            shouldShowRationale -> showMicRationaleDialog()
            alreadyAsked -> openAppPermissionSettings()
            else -> {
                prefs.edit().putBoolean(KEY_MIC_ASKED, true).apply()
                requestMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    private fun showMicRationaleDialog() {
        AlertDialog.Builder(this)
            .setTitle(R.string.mic_rationale_title)
            .setMessage(R.string.mic_rationale_message)
            .setPositiveButton(R.string.step3_btn) { _, _ ->
                getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putBoolean(KEY_MIC_ASKED, true)
                    .apply()
                requestMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun openAppPermissionSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
        }
        startActivity(intent)
    }

    private fun updateStatusBadges() {
        applyBadgeState(tvStatusStep1, isKeylansEnabled())
        applyBadgeState(tvStatusStep2, isKeylansSelected())
        val micGranted = hasMicPermission()
        applyBadgeState(tvStatusStep3, micGranted)
        if (micGranted) {
            tvMicNoticeBanner.visibility = View.GONE
            btnStep3Mic.setText(R.string.step3_btn)
        } else {
            updateMicButtonLabelIfPermanentlyDenied()
        }
    }

    private fun updateMicButtonLabelIfPermanentlyDenied() {
        if (hasMicPermission()) return
        val alreadyAsked = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_MIC_ASKED, false)
        val shouldShowRationale = shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)
        if (alreadyAsked && !shouldShowRationale) {
            btnStep3Mic.setText(R.string.step3_btn_settings)
        } else {
            btnStep3Mic.setText(R.string.step3_btn)
        }
    }

    private fun applyBadgeState(badge: TextView, active: Boolean) {
        if (active) {
            badge.setText(R.string.status_done)
            badge.setBackgroundResource(R.drawable.bg_status_done)
            badge.setTextColor(ContextCompat.getColor(this, R.color.status_done_text))
        } else {
            badge.setText(R.string.status_pending)
            badge.setBackgroundResource(R.drawable.bg_status_pending)
            badge.setTextColor(ContextCompat.getColor(this, R.color.status_pending_text))
        }
    }

    private fun isKeylansEnabled(): Boolean {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        return imm.enabledInputMethodList.any { it.packageName == packageName }
    }

    private fun isKeylansSelected(): Boolean {
        val currentDefault = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD
        ).orEmpty()
        return currentDefault.startsWith("$packageName/")
    }

    private fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    companion object {
        const val EXTRA_REQUEST_MIC = "extra_request_mic"
        private const val PREFS_NAME = "keylans_main_prefs"
        private const val KEY_MIC_ASKED = "mic_permission_asked"
    }
}
