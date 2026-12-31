package com.sia.assistant.presentation.ui.settings

import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.sia.assistant.R
import com.sia.assistant.data.repository.AppRepository
import com.sia.assistant.domain.model.LlmProvider
import com.sia.assistant.network.ModelFetcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsActivity : AppCompatActivity() {

    private lateinit var providerSpinner: Spinner
    private lateinit var llmKey: EditText
    private lateinit var llmBase: EditText
    private lateinit var llmModel: EditText
    private lateinit var searchKey: EditText
    private lateinit var searchBase: EditText
    private lateinit var voiceSpinner: Spinner
    private lateinit var fetchModelsBtn: Button
    private lateinit var modelsStatus: TextView
    private var initializing = true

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

        val repository = AppRepository.getInstance(this)

        providerSpinner = findViewById(R.id.provider_spinner)
        llmKey = findViewById(R.id.llm_api_key)
        llmBase = findViewById(R.id.llm_base_url)
        llmModel = findViewById(R.id.llm_model)
        searchKey = findViewById(R.id.search_api_key)
        searchBase = findViewById(R.id.search_base_url)
        voiceSpinner = findViewById(R.id.voice_spinner)
        fetchModelsBtn = findViewById(R.id.fetch_models)
        modelsStatus = findViewById(R.id.models_status)

        // Providers spinner
        val providers = LlmProvider.values()
        val adapter = ArrayAdapter<String>(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            providers.map { it.displayName }
        )
        providerSpinner.adapter = adapter

        // Voice spinner
        val voiceAdapter = ArrayAdapter<String>(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            voiceOptions.map { it.second }
        )
        voiceSpinner.adapter = voiceAdapter

        providerSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (initializing) return
                val provider = providers[position]
                llmBase.setText(LlmProvider.defaultBaseUrl(provider))
                llmModel.setText(LlmProvider.defaultModel(provider))
                modelsStatus.text = ""
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        lifecycleScope.launch {
            val config = repository.getProviderConfig()
            val currentProvider = config["provider"] ?: "openai"
            val provider = LlmProvider.fromId(currentProvider)
            providers.forEachIndexed { index, p ->
                if (p.id == provider.id) providerSpinner.setSelection(index)
            }
            llmKey.setText(config["apiKey"] ?: "")
            val base = config["baseUrl"].orEmpty()
            llmBase.setText(base.ifEmpty { LlmProvider.defaultBaseUrl(provider) })
            val model = config["model"].orEmpty()
            llmModel.setText(model.ifEmpty { LlmProvider.defaultModel(provider) })
            searchKey.setText(repository.getSetting("search_api_key") ?: "")
            searchBase.setText(repository.getSetting("search_base_url") ?: "https://api.serpapi.com/search")
            val savedVoice = repository.getSetting("voice_name") ?: "en-IN-NeerjaNeural"
            voiceOptions.forEachIndexed { index, option ->
                if (option.first == savedVoice) voiceSpinner.setSelection(index)
            }
            initializing = false
        }

        // Fetch all models for the current provider (free + paid)
        fetchModelsBtn.setOnClickListener {
            val provider = providers[providerSpinner.selectedItemPosition]
            val key = llmKey.text.toString().trim()
            val base = llmBase.text.toString().trim().ifEmpty { LlmProvider.defaultBaseUrl(provider) }
            fetchModelsBtn.isEnabled = false
            modelsStatus.text = "Fetching models…"
            lifecycleScope.launch {
                val result = withContext(Dispatchers.IO) {
                    ModelFetcher().fetch(provider, key, base)
                }
                fetchModelsBtn.isEnabled = true
                if (result.error != null) {
                    modelsStatus.text = "Error: ${result.error}"
                    Toast.makeText(this@SettingsActivity, "Model fetch failed: ${result.error}", Toast.LENGTH_LONG).show()
                } else {
                    modelsStatus.text = "${result.models.size} models loaded — tap Fetch Models to change"
                    showModelPicker(result.models)
                }
            }
        }

        llmKey.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        searchKey.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD

        findViewById<Button>(R.id.save_settings).setOnClickListener {
            lifecycleScope.launch {
                val selectedProvider = providers[providerSpinner.selectedItemPosition]
                repository.saveProviderConfig(
                    selectedProvider.id,
                    llmKey.text.toString().trim(),
                    llmBase.text.toString().trim().ifEmpty { LlmProvider.defaultBaseUrl(selectedProvider) },
                    llmModel.text.toString().trim().ifEmpty { LlmProvider.defaultModel(selectedProvider) }
                )
                repository.saveSetting("search_api_key", searchKey.text.toString().trim())
                repository.saveSetting("search_base_url", searchBase.text.toString().trim().ifEmpty { "https://api.serpapi.com/search" })
                repository.saveSetting("voice_name", voiceOptions[voiceSpinner.selectedItemPosition].first)
            }
            Toast.makeText(this, "Settings saved", Toast.LENGTH_SHORT).show()
            finish()
        }

        val hint = findViewById<TextView>(R.id.settings_hint)
        hint.text = getString(R.string.settings_hint)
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

        val dialog = AlertDialog.Builder(this)
            .setTitle("Choose Model (${models.size})")
            .setView(layout)
            .setNegativeButton("Cancel", null)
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
}
