package com.sia.assistant.presentation.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import com.sia.assistant.R
import com.sia.assistant.data.repository.AppRepository
import com.sia.assistant.domain.model.LlmProvider
import com.sia.assistant.network.ModelFetcher
import com.sia.assistant.presentation.ui.sheets.MemoryBottomSheet
import com.sia.assistant.presentation.ui.sheets.RemindersBottomSheet
import com.sia.assistant.service.accessibility.ScreenAutomation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    private lateinit var voiceSpinner: Spinner
    private lateinit var fetchModelsBtn: MaterialButton
    private lateinit var modelsStatus: TextView

    private var selectedProvider: LlmProvider = LlmProvider.OPENAI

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

        providerDropdown = findViewById(R.id.provider_dropdown)
        ollamaNote = findViewById(R.id.ollama_note)
        llmKey = findViewById(R.id.llm_api_key)
        llmBase = findViewById(R.id.llm_base_url)
        llmModel = findViewById(R.id.llm_model)
        switchWebSearch = findViewById(R.id.switch_web_search)
        searchKey = findViewById(R.id.search_api_key)
        searchBase = findViewById(R.id.search_base_url)
        switchAutoSpeak = findViewById(R.id.switch_auto_speak)
        voiceSpinner = findViewById(R.id.voice_spinner)
        fetchModelsBtn = findViewById(R.id.fetch_models)
        modelsStatus = findViewById(R.id.models_status)

        val providers = LlmProvider.values()
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_dropdown_item_1line,
            providers.map { it.displayName }
        )
        providerDropdown.setAdapter(adapter)

        val voiceAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            voiceOptions.map { it.second }
        )
        voiceSpinner.adapter = voiceAdapter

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

        val savedVoice = repository.getSetting("voice_name") ?: "en-IN-NeerjaNeural"
        voiceOptions.forEachIndexed { index, option ->
            if (option.first == savedVoice) voiceSpinner.setSelection(index)
        }

        // Only update defaults when user explicitly picks a DIFFERENT provider
        providerDropdown.setOnItemClickListener { _, _, position, _ ->
            val picked = providers[position]
            selectedProvider = picked
            llmBase.setText(LlmProvider.defaultBaseUrl(picked))
            llmModel.setText(LlmProvider.defaultModel(picked))
            ollamaNote.visibility = if (picked == LlmProvider.OLLAMA) View.VISIBLE else View.GONE
            modelsStatus.text = ""
        }

        // Fetch all models for the current provider (free + paid) and let user pick
        fetchModelsBtn.setOnClickListener {
            val provider = providers.firstOrNull { it.displayName == providerDropdown.text.toString() }
                ?: selectedProvider
            val key = llmKey.text?.toString().orEmpty().trim()
            val base = llmBase.text?.toString().orEmpty().trim()
                .ifEmpty { LlmProvider.defaultBaseUrl(provider) }
            fetchModelsBtn.isEnabled = false
            modelsStatus.text = "Fetching models…"
            lifecycleScope.launch {
                val result = withContext(Dispatchers.IO) {
                    ModelFetcher().fetch(provider, key, base)
                }
                fetchModelsBtn.isEnabled = true
                if (result.error != null) {
                    modelsStatus.text = "Error: ${result.error}"
                    Toast.makeText(
                        this@SettingsActivity,
                        "Model fetch failed: ${result.error}",
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    modelsStatus.text = "${result.models.size} models loaded — pick one"
                    showModelPicker(result.models)
                }
            }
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
            val provider = providers.firstOrNull { it.displayName == providerDropdown.text.toString() }
                ?: selectedProvider
            repository.saveProviderConfig(
                provider.id,
                llmKey.text?.toString().orEmpty().trim(),
                llmBase.text?.toString().orEmpty().trim().ifEmpty { LlmProvider.defaultBaseUrl(provider) },
                llmModel.text?.toString().orEmpty().trim().ifEmpty { LlmProvider.defaultModel(provider) }
            )
            repository.saveBoolean("web_search_enabled", switchWebSearch.isChecked)
            repository.saveSetting("search_api_key", searchKey.text?.toString().orEmpty().trim())
            repository.saveSetting(
                "search_base_url",
                searchBase.text?.toString().orEmpty().trim().ifEmpty { "https://api.serpapi.com/search" }
            )
            repository.saveBoolean("auto_speak", switchAutoSpeak.isChecked)
            repository.saveSetting("voice_name", voiceOptions[voiceSpinner.selectedItemPosition].first)

            Toast.makeText(this, R.string.settings_saved, Toast.LENGTH_SHORT).show()
            finish()
        }

        refreshPermissionBadges()
    }

    /** Searchable dialog listing every fetched model (free + paid). */
    private fun showModelPicker(models: List<String>) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 0)
        }
        val search = EditText(this).apply {
            hint = "Search models…"
            setSingleLine()
        }
        val listView = ListView(this)
        val listAdapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, models)
        listView.adapter = listAdapter
        layout.addView(search)
        layout.addView(listView)

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle("Choose Model (${models.size})")
            .setView(layout)
            .setNegativeButton(R.string.cancel, null)
            .create()

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString()?.trim()?.lowercase().orEmpty()
                listAdapter.clear()
                if (q.isEmpty()) listAdapter.addAll(models)
                else listAdapter.addAll(models.filter { it.lowercase().contains(q) })
                listAdapter.notifyDataSetChanged()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        listView.setOnItemClickListener { _, _, position, _ ->
            val chosen = listAdapter.getItem(position) ?: return@setOnItemClickListener
            llmModel.setText(chosen)
            modelsStatus.text = "Selected: $chosen"
            dialog.dismiss()
        }
        dialog.show()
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
    }
}
