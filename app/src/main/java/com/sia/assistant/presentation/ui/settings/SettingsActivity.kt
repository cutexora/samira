package com.sia.assistant.presentation.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.sia.assistant.R
import com.sia.assistant.agent.AgentTools
import com.sia.assistant.data.repository.AppRepository
import com.sia.assistant.di.SiaApp
import com.sia.assistant.presentation.ui.login.LoginActivity
import com.sia.assistant.presentation.ui.sheets.MemoryBottomSheet
import com.sia.assistant.presentation.ui.sheets.RemindersBottomSheet
import com.sia.assistant.service.accessibility.ScreenAutomation

class SettingsActivity : AppCompatActivity() {

    private lateinit var repository: AppRepository
    private lateinit var accountStatus: TextView
    private lateinit var btnLogin: MaterialButton
    private lateinit var btnLogout: MaterialButton
    private lateinit var switchThinking: MaterialSwitch
    private lateinit var switchWebSearch: MaterialSwitch
    private lateinit var switchAutoSpeak: MaterialSwitch
    private lateinit var switchAgent: MaterialSwitch
    private lateinit var voiceSpinner: Spinner

    private val voiceOptions = listOf(
        "en-IN-NeerjaNeural" to "Neerja — Indian English (Female)",
        "en-IN-NeerjaExpressiveNeural" to "Neerja Expressive — Indian English (Female)",
        "hi-IN-SwaraNeural" to "Swara — Hindi (Female)",
        "en-US-AvaNeural" to "Ava — US English (Female)",
        "en-US-AriaNeural" to "Aria — US English (Female)",
        "en-GB-SoniaNeural" to "Sonia — UK English (Female)"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        repository = AppRepository.getInstance(this)

        findViewById<MaterialToolbar>(R.id.settings_toolbar).setNavigationOnClickListener {
            finish()
        }

        accountStatus = findViewById(R.id.account_status)
        btnLogin = findViewById(R.id.btn_login)
        btnLogout = findViewById(R.id.btn_logout)
        switchThinking = findViewById(R.id.switch_thinking)
        switchWebSearch = findViewById(R.id.switch_web_search)
        switchAutoSpeak = findViewById(R.id.switch_auto_speak)
        switchAgent = findViewById(R.id.switch_agent)
        voiceSpinner = findViewById(R.id.voice_spinner)

        val voiceAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            voiceOptions.map { it.second }
        )
        voiceSpinner.adapter = voiceAdapter

        switchThinking.isChecked = repository.getBoolean("thinking_enabled", false)
        switchWebSearch.isChecked = repository.getBoolean("web_search_enabled", true)
        switchAutoSpeak.isChecked = repository.getBoolean("auto_speak", false)
        switchAgent.isChecked = repository.getBoolean("agent_enabled", true)

        val savedVoice = repository.getSetting("voice_name") ?: "en-IN-NeerjaNeural"
        voiceOptions.forEachIndexed { index, option ->
            if (option.first == savedVoice) voiceSpinner.setSelection(index)
        }

        btnLogin.setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
        }

        btnLogout.setOnClickListener {
            (application as SiaApp).deepSeek.logout()
            refreshAccountUi()
            Toast.makeText(this, R.string.logout_toast, Toast.LENGTH_SHORT).show()
        }

        // Permission Rows
        findViewById<View>(R.id.perm_row_mic).setOnClickListener {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), REQ_PERM)
        }
        findViewById<View>(R.id.perm_row_sms).setOnClickListener {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.SEND_SMS), REQ_PERM)
        }
        findViewById<View>(R.id.perm_row_phone).setOnClickListener {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CALL_PHONE), REQ_PERM)
        }
        findViewById<View>(R.id.perm_row_accessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        findViewById<View>(R.id.perm_row_termux).setOnClickListener {
            val termuxInstalled = runCatching {
                packageManager.getPackageInfo("com.termux", 0)
                true
            }.getOrDefault(false)
            if (!termuxInstalled) {
                Toast.makeText(this, R.string.termux_not_installed, Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            if (ContextCompat.checkSelfPermission(this, AgentTools.TERMUX_PERMISSION) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(AgentTools.TERMUX_PERMISSION),
                    REQ_TERMUX
                )
            } else {
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.perm_termux)
                    .setMessage(getString(R.string.termux_ready) + "\n\n" + getString(R.string.termux_allow_external_hint))
                    .setPositiveButton(R.string.done, null)
                    .show()
            }
        }

        // Data Management Actions
        findViewById<MaterialButton>(R.id.btn_manage_memory).setOnClickListener {
            MemoryBottomSheet().show(supportFragmentManager, "memory")
        }
        findViewById<MaterialButton>(R.id.btn_manage_reminders).setOnClickListener {
            RemindersBottomSheet().show(supportFragmentManager, "reminders")
        }
        findViewById<MaterialButton>(R.id.btn_reset_all).setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.reset_title)
                .setMessage(R.string.reset_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete) { _, _ ->
                    repository.clearAll()
                    Toast.makeText(this, "All app data cleared", Toast.LENGTH_SHORT).show()
                    finish()
                }
                .show()
        }

        // Save Button
        findViewById<MaterialButton>(R.id.save_settings).setOnClickListener {
            repository.saveBoolean("thinking_enabled", switchThinking.isChecked)
            repository.saveBoolean("web_search_enabled", switchWebSearch.isChecked)
            repository.saveBoolean("auto_speak", switchAutoSpeak.isChecked)
            repository.saveBoolean("agent_enabled", switchAgent.isChecked)
            repository.saveSetting("voice_name", voiceOptions[voiceSpinner.selectedItemPosition].first)

            Toast.makeText(this, R.string.settings_saved, Toast.LENGTH_SHORT).show()
            finish()
        }

        refreshAccountUi()
        refreshPermissionBadges()
    }

    override fun onResume() {
        super.onResume()
        refreshAccountUi()
        refreshPermissionBadges()
    }

    private fun refreshAccountUi() {
        val loggedIn = (application as SiaApp).deepSeek.isLoggedIn()
        if (loggedIn) {
            accountStatus.text = getString(R.string.account_logged_in)
            accountStatus.setTextColor(ContextCompat.getColor(this, R.color.sia_success))
            btnLogin.text = getString(R.string.account_relogin_btn)
            btnLogout.visibility = View.VISIBLE
        } else {
            accountStatus.text = getString(R.string.account_not_logged_in)
            accountStatus.setTextColor(ContextCompat.getColor(this, R.color.sia_text_secondary))
            btnLogin.text = getString(R.string.account_login_btn)
            btnLogout.visibility = View.GONE
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refreshPermissionBadges()
    }

    private fun refreshPermissionBadges() {
        updateBadge(R.id.badge_mic, hasPermission(Manifest.permission.RECORD_AUDIO))
        updateBadge(R.id.badge_sms, hasPermission(Manifest.permission.SEND_SMS))
        updateBadge(R.id.badge_phone, hasPermission(Manifest.permission.CALL_PHONE))
        updateBadge(R.id.badge_accessibility, ScreenAutomation.available())
        val termuxOk = runCatching {
            packageManager.getPackageInfo("com.termux", 0)
            ContextCompat.checkSelfPermission(this, AgentTools.TERMUX_PERMISSION) ==
                PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        updateBadge(R.id.badge_termux, termuxOk)
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun updateBadge(viewId: Int, granted: Boolean) {
        val badge = findViewById<TextView>(viewId)
        if (granted) {
            badge.text = getString(R.string.status_granted)
            badge.setTextColor(ContextCompat.getColor(this, R.color.sia_success))
            badge.setBackgroundResource(R.drawable.bg_badge_granted)
        } else {
            badge.text = getString(R.string.status_enable)
            badge.setTextColor(ContextCompat.getColor(this, R.color.sia_primary))
            badge.setBackgroundResource(R.drawable.bg_badge_enable)
        }
    }

    companion object {
        private const val REQ_PERM = 2001
        private const val REQ_TERMUX = 2002
    }
}
