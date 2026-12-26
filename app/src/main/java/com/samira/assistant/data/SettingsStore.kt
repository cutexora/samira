package com.samira.assistant.data

import android.content.Context
import android.content.SharedPreferences

/** Lightweight key-value settings (API keys, base URLs, model). */
class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("samira_settings", Context.MODE_PRIVATE)

    var llmApiKey: String
        get() = prefs.getString("llm_api_key", "") ?: ""
        set(v) = prefs.edit().putString("llm_api_key", v).apply()

    var llmBaseUrl: String
        get() = prefs.getString("llm_base_url", "https://api.openai.com/v1") ?: ""
        set(v) = prefs.edit().putString("llm_base_url", v).apply()

    var llmModel: String
        get() = prefs.getString("llm_model", "gpt-4o-mini") ?: ""
        set(v) = prefs.edit().putString("llm_model", v).apply()

    var searchApiKey: String
        get() = prefs.getString("search_api_key", "") ?: ""
        set(v) = prefs.edit().putString("search_api_key", v).apply()

    var searchBaseUrl: String
        get() = prefs.getString("search_base_url", "https://api.serpapi.com/search") ?: ""
        set(v) = prefs.edit().putString("search_base_url", v).apply()
}
