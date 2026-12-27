package com.samira.assistant.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.preferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.context.createDataStore
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.flow.value

object AppPreferences {
    private const val FILE_NAME = "samira_prefs"
    private var dataStore: androidx.datastore.preferences.core.PreferencesDataStore? = null

    fun init(context: Context) {
        dataStore = context.createDataStore(FILE_NAME)
    }

    private val store: androidx.datastore.preferences.core.PreferencesDataStore
        get() = dataStore ?: error("AppPreferences not initialized. Call init() first.")

    // LLM settings
    private val LLM_API_KEY = stringPreferencesKey("llm_api_key")
    private val LLM_BASE_URL = stringPreferencesKey("llm_base_url")
    private val LLM_MODEL = stringPreferencesKey("llm_model")
    private val SEARCH_API_KEY = stringPreferencesKey("search_api_key")
    private val SEARCH_BASE_URL = stringPreferencesKey("search_base_url")

    // Voice settings
    private val VOICE_ENABLED = preferencesKey<Boolean>("voice_enabled")
    private val TTS_RATE = preferencesKey<Float>("tts_rate")
    private val TTS_PITCH = preferencesKey<Float>("tts_pitch")

    // UI settings
    private val THEME_MODE = preferencesKey<Int>("theme_mode") // 0=system,1=light,2=dark
    private val LANGUAGE = preferencesKey<String>("language") // en, hi, bilingual

    suspend fun putString(key: String, value: String) {
        store.edit { it[stringPreferencesKey(key)] = value }
    }

    suspend fun getString(key: String, default: String = ""): String {
        return store.data.map { prefs ->
            val k = stringPreferencesKey(key)
            prefs[k] ?: default
        }.first()
    }

    suspend fun putBoolean(key: String, value: Boolean) {
        store.edit { it[preferencesKey<Boolean>(key)] = value }
    }

    suspend fun getBoolean(key: String, default: Boolean): Boolean {
        return store.data.map { prefs ->
            val k = preferencesKey<Boolean>(key)
            prefs[k] ?: default
        }.first()
    }

    suspend fun putInt(key: String, value: Int) {
        store.edit { it[preferencesKey<Int>(key)] = value }
    }

    suspend fun getInt(key: String, default: Int): Int {
        return store.data.map { prefs ->
            val k = preferencesKey<Int>(key)
            prefs[k] ?: default
        }.first()
    }

    suspend fun putFloat(key: String, value: Float) {
        store.edit { it[preferencesKey<Float>(key)] = value }
    }

    suspend fun getFloat(key: String, default: Float): Float {
        return store.data.map { prefs ->
            val k = preferencesKey<Float>(key)
            prefs[k] ?: default
        }.first()
    }

    // Typed convenience
    var llmApiKey: StateFlow<String>
        get() = store.data.map { it[LLM_API_KEY] ?: "" }.stateFlowIn(coroutineContext = kotlinx.coroutines.Dispatchers.Default)

    fun setLlmApiKey(value: String) = runBlocking { putString("llm_api_key", value) }
    fun getLlmApiKey() = runBlocking { getString("llm_api_key") }
    fun setLlmBaseUrl(value: String) = runBlocking { putString("llm_base_url", value) }
    fun getLlmBaseUrl() = runBlocking { getString("llm_base_url", "https://api.openai.com/v1") }
    fun setLlmModel(value: String) = runBlocking { putString("llm_model", value) }
    fun getLlmModel() = runBlocking { getString("llm_model", "gpt-4o-mini") }
    fun setSearchApiKey(value: String) = runBlocking { putString("search_api_key", value) }
    fun getSearchApiKey() = runBlocking { getString("search_api_key") }
    fun setSearchBaseUrl(value: String) = runBlocking { putString("search_base_url", value) }
    fun getSearchBaseUrl() = runBlocking { getString("search_base_url", "https://api.serpapi.com/search") }
    fun setVoiceEnabled(value: Boolean) = runBlocking { putBoolean("voice_enabled", value) }
    fun isVoiceEnabled() = runBlocking { getBoolean("voice_enabled", true) }
    fun setThemeMode(value: Int) = runBlocking { putInt("theme_mode", value) }
    fun getThemeMode() = runBlocking { getInt("theme_mode", 0) }
    fun setLanguage(value: String) = runBlocking { putString("language", value) }
    fun getLanguage() = runBlocking { getString("language", "bilingual") }
}
