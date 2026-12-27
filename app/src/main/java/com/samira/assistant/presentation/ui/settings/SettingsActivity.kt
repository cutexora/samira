package com.samira.assistant.presentation.ui.settings

import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.samira.assistant.R
import com.samira.assistant.data.repository.AppRepository
import com.samira.assistant.domain.model.LlmProvider
import com.samira.assistant.domain.model.LlmProviderConfig
import kotlinx.coroutines.launch

class SettingsActivity : AppCompatActivity() {

    private lateinit var providerSpinner: Spinner
    private lateinit var llmKey: EditText
    private lateinit var llmBase: EditText
    private lateinit var llmModel: EditText
    private lateinit var searchKey: EditText
    private lateinit var searchBase: EditText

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

        // Setup provider spinner
        val providers = LlmProvider.values()
        val adapter = ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item,
            providers.map { it.displayName })
        providerSpinner.adapter = adapter

        lifecycleScope.launch {
            val config = repository.getProviderConfig()
            // Set spinner selection
            val currentProvider = config["provider"] ?: "openai"
            providers.forEachIndexed { index, p ->
                if (p.id == currentProvider) providerSpinner.setSelection(index)
            }
            llmKey.setText(config["apiKey"] ?: "")
            llmBase.setText(config["baseUrl"] ?: "")
            llmModel.setText(config["model"] ?: "")
            searchKey.setText(repository.getSetting("search_api_key") ?: "")
            searchBase.setText(repository.getSetting("search_base_url") ?: "https://api.serpapi.com/search")
        }

        // When provider changes, update defaults
        providerSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val selected = LlmProvider.values()[position]
                lifecycleScope.launch {
                    llmBase.setText(LlmProvider.defaultBaseUrl(selected))
                    llmModel.setText(LlmProvider.defaultModel(selected))
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        llmKey.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        searchKey.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD

        findViewById<Button>(R.id.save_settings).setOnClickListener {
            lifecycleScope.launch {
                val selectedProvider = LlmProvider.values()[providerSpinner.selectedItemPosition]
                repository.saveProviderConfig(
                    selectedProvider.id,
                    llmKey.text.toString().trim(),
                    llmBase.text.toString().trim().ifEmpty { LlmProvider.defaultBaseUrl(selectedProvider) },
                    llmModel.text.toString().trim().ifEmpty { LlmProvider.defaultModel(selectedProvider) }
                )
                repository.saveSetting("search_api_key", searchKey.text.toString().trim())
                repository.saveSetting("search_base_url", searchBase.text.toString().trim().ifEmpty { "https://api.serpapi.com/search" })
            }
            Toast.makeText(this, "Settings saved", Toast.LENGTH_SHORT).show()
            finish()
        }

        val hint = findViewById<TextView>(R.id.settings_hint)
        hint.text = getString(R.string.settings_hint)
    }
}
