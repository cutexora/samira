package com.samira.assistant.ui

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.samira.assistant.R
import com.samira.assistant.data.SettingsStore

class SettingsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        val settings = SettingsStore(applicationContext)

        val key = findViewById<EditText>(R.id.llm_api_key)
        val base = findViewById<EditText>(R.id.llm_base_url)
        val model = findViewById<EditText>(R.id.llm_model)
        val sKey = findViewById<EditText>(R.id.search_api_key)
        val sBase = findViewById<EditText>(R.id.search_base_url)

        key.setText(settings.llmApiKey)
        base.setText(settings.llmBaseUrl)
        model.setText(settings.llmModel)
        sKey.setText(settings.searchApiKey)
        sBase.setText(settings.searchBaseUrl)

        key.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD

        findViewById<Button>(R.id.save).setOnClickListener {
            settings.llmApiKey = key.text.toString().trim()
            settings.llmBaseUrl = base.text.toString().trim().ifBlank { "https://api.openai.com/v1" }
            settings.llmModel = model.text.toString().trim()
            settings.searchApiKey = sKey.text.toString().trim()
            settings.searchBaseUrl = sBase.text.toString().trim().ifBlank { "https://api.serpapi.com/search" }
            Toast.makeText(this, "Settings saved", android.widget.Toast.LENGTH_SHORT).show()
            finish()
        }

        val hint = findViewById<TextView>(R.id.permissions_hint)
        hint.text = getString(R.string.permissions_hint)
    }
}
