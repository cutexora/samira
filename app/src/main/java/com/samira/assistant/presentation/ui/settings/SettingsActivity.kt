package com.samira.assistant.presentation.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import com.samira.assistant.R
import com.samira.assistant.data.repository.AppRepository
import com.samira.assistant.domain.model.LlmProvider
import com.samira.assistant.presentation.ui.sheets.MemoryBottomSheet
import com.samira.assistant.presentation.ui.sheets.RemindersBottomSheet
import com.samira.assistant.service.accessibility.ScreenAutomation

class SettingsActivity : AppCompatActivity() {

    private lateinit var repository: AppRepository
    private lateinit var providerDropdown: AutoCompleteTextView
    private lateinit var ollamaNote: TextView
    private lateinit var llmKey: TextInputEditText
    private lateinit var llmBase: TextInputEditText
    private lateinit var llmModel: TextInputEditText
    private lateinit var switchWebSearch: MaterialSwitch
    private lateinit var searchKey: TextInputEditText
    private lateinit var searchBase: TextInputEditText
    private lateinit var switchAutoSpeak: MaterialSwitch

    private var selectedProvider: LlmProvider = LlmProvider.OPENAI

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        repository = AppRepository.getInstance(this)

        findViewById<MaterialToolbar>(R.id.settings_toolbar).setNavigationOnClickListener {
            finish()
        }

        providerDropdown = findViewById(R.id.provider_dropdown)
        ollamaNote = findViewById(R.id.ollama_note)
        llmKey = findViewById(R.id.llm_api_key)
        llmBase = findViewById(R.id.llm_base_url)
        llmModel = findViewById(R.id.llm_model)
        switchWebSearch = findViewById(R.id.switch_web_search)
        searchKey = findViewById(R.id.search_api_key)
        searchBase = findViewById(R.id.search_base_url)
        switchAutoSpeak = findViewById(R.id.switch_auto_speak)

        val providers = LlmProvider.values()
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_dropdown_item_1line,
            providers.map { it.displayName }
        )
        providerDropdown.setAdapter(adapter)

        // Load saved configuration cleanly WITHOUT overwriting custom URL/model
        val config = repository.getProviderConfig()
        selectedProvider = LlmProvider.fromId(config["provider"] ?: LlmProvider.OPENAI.id)
        providerDropdown.setText(selectedProvider.displayName, false)
        llmKey.setText(config["apiKey"].orEmpty())
        llmBase.setText(config["baseUrl"].orEmpty())
        llmModel.setText(config["model"].orEmpty())
        ollamaNote.visibility = if (selectedProvider == LlmProvider.OLLAMA) View.VISIBLE else View.GONE

        switchWebSearch.isChecked = repository.getBoolean("web_search_enabled", true)
        searchKey.setText(repository.getSetting("search_api_key").orEmpty())
        searchBase.setText(
            repository.getSetting("search_base_url").orEmpty()
                .ifBlank { "https://api.serpapi.com/search" }
        )
        switchAutoSpeak.isChecked = repository.getBoolean("auto_speak", false)

        // Only update defaults when user explicitly picks a DIFFERENT provider
        providerDropdown.setOnItemClickListener { _, _, position, _ ->
            val picked = providers[position]
            selectedProvider = picked
            llmBase.setText(LlmProvider.defaultBaseUrl(picked))
            llmModel.setText(LlmProvider.defaultModel(picked))
            ollamaNote.visibility = if (picked == LlmProvider.OLLAMA) View.VISIBLE else View.GONE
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
            repository.saveProviderConfig(
                selectedProvider.id,
                llmKey.text?.toString().orEmpty().trim(),
                llmBase.text?.toString().orEmpty().trim().ifEmpty { LlmProvider.defaultBaseUrl(selectedProvider) },
                llmModel.text?.toString().orEmpty().trim().ifEmpty { LlmProvider.defaultModel(selectedProvider) }
            )
            repository.saveBoolean("web_search_enabled", switchWebSearch.isChecked)
            repository.saveSetting("search_api_key", searchKey.text?.toString().orEmpty().trim())
            repository.saveSetting(
                "search_base_url",
                searchBase.text?.toString().orEmpty().trim().ifEmpty { "https://api.serpapi.com/search" }
            )
            repository.saveBoolean("auto_speak", switchAutoSpeak.isChecked)

            Toast.makeText(this, R.string.settings_saved, Toast.LENGTH_SHORT).show()
            finish()
        }

        refreshPermissionBadges()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionBadges()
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
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun updateBadge(viewId: Int, granted: Boolean) {
        val badge = findViewById<TextView>(viewId)
        if (granted) {
            badge.text = getString(R.string.status_granted)
            badge.setTextColor(ContextCompat.getColor(this, R.color.samira_success))
            badge.setBackgroundResource(R.drawable.bg_badge_granted)
        } else {
            badge.text = getString(R.string.status_enable)
            badge.setTextColor(ContextCompat.getColor(this, R.color.samira_primary))
            badge.setBackgroundResource(R.drawable.bg_badge_enable)
        }
    }

    companion object {
        private const val REQ_PERM = 2001
    }
}
