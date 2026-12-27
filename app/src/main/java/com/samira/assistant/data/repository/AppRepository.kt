package com.samira.assistant.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.*

class AppRepository(private val context: Context) {

    companion object {
        @Volatile private var INSTANCE: AppRepository? = null

        fun getInstance(context: Context): AppRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AppRepository(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private val PREFS_NAME = "samira_app"
    private val prefs: SharedPreferences by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val gson = Gson()

    // ---------- Chat ----------
    fun saveChatMessage(role: String, content: String) {
        val key = "chat_${System.currentTimeMillis()}"
        val map = hashMapOf<String, Any>()
        map["role"] = role
        map["content"] = content
        map["ts"] = System.currentTimeMillis()
        val json = gson.toJson(map)
        prefs.edit().putString(key, json).apply()
    }

    fun getChatHistory(): List<Map<String, String>> {
        val result = mutableListOf<Map<String, String>>()
        for (key in prefs.all.keys) {
            if (!key.startsWith("chat_")) continue
            val json = prefs.getString(key, null) ?: continue
            val map = gson.fromJson(json, object : TypeToken<Map<String, Any>>() {}.type) ?: continue
            val entry = hashMapOf<String, String>()
            entry["role"] = map["role"]?.toString() ?: ""
            entry["content"] = map["content"]?.toString() ?: ""
            entry["ts"] = map["ts"]?.toString() ?: "0"
            result.add(entry)
        }
        return result.sortedByDescending { it["ts"]?.toLongOrNull() ?: 0L }.take(50)
    }

    fun clearChat() {
        prefs.edit().apply {
            for (key in prefs.all.keys) {
                if (key.startsWith("chat_")) remove(key)
            }
            apply()
        }
    }

    // ---------- Memory ----------
    fun saveMemory(key: String, value: String) {
        prefs.edit().putString("mem_$key", value).apply()
    }

    fun getMemory(key: String): String? = prefs.getString("mem_$key", null)

    fun getAllMemory(): Map<String, String> {
        val result = hashMapOf<String, String>()
        for (key in prefs.all.keys) {
            if (!key.startsWith("mem_")) continue
            result[key.removePrefix("mem_")] = prefs.getString(key, "") ?: ""
        }
        return result
    }

    fun deleteMemory(key: String) {
        prefs.edit().remove("mem_$key").apply()
    }

    fun clearMemory() {
        prefs.edit().apply {
            for (key in prefs.all.keys) {
                if (key.startsWith("mem_")) remove(key)
            }
            apply()
        }
    }

    // ---------- Reminders ----------
    fun saveReminder(title: String, scheduledAt: Long): Long {
        val id = System.currentTimeMillis()
        val map = hashMapOf<String, Any>()
        map["title"] = title
        map["at"] = scheduledAt
        prefs.edit().putString("rem_$id", gson.toJson(map)).apply()
        return id
    }

    fun getPendingReminders(): List<Map<String, Any>> {
        val result = mutableListOf<Map<String, Any>>()
        for (key in prefs.all.keys) {
            if (!key.startsWith("rem_")) continue
            val json = prefs.getString(key, null) ?: continue
            val map = gson.fromJson(json, object : TypeToken<Map<String, Any>>() {}.type) ?: continue
            map["id"] = key.removePrefix("rem_")
            result.add(map)
        }
        return result.sortedByDescending { it["at"] as? Long ?: 0L }
    }

    fun markReminderCompleted(id: Long) {
        prefs.edit().remove("rem_$id").apply()
    }

    fun deleteReminder(id: Long) {
        prefs.edit().remove("rem_$id").apply()
    }

    // ---------- Device Actions ----------
    fun logDeviceAction(type: String, target: String, params: String): Long {
        val id = System.currentTimeMillis()
        val map = hashMapOf<String, Any>()
        map["type"] = type
        map["target"] = target
        map["params"] = params
        map["status"] = "pending"
        map["ts"] = System.currentTimeMillis()
        prefs.edit().putString("act_$id", gson.toJson(map)).apply()
        return id
    }

    fun markActionSuccess(id: Long) {
        val key = "act_$id"
        val json = prefs.getString(key, null) ?: return
        val map = gson.fromJson(json, object : TypeToken<Map<String, Any>>() {}.type) ?: return
        map["status"] = "success"
        prefs.edit().putString(key, gson.toJson(map)).apply()
    }

    fun markActionFailed(id: Long) {
        val key = "act_$id"
        val json = prefs.getString(key, null) ?: return
        val map = gson.fromJson(json, object : TypeToken<Map<String, Any>>() {}.type) ?: return
        map["status"] = "failed"
        prefs.edit().putString(key, gson.toJson(map)).apply()
    }

    fun getRecentActions(): List<Map<String, Any>> {
        val result = mutableListOf<Map<String, Any>>()
        for (key in prefs.all.keys) {
            if (!key.startsWith("act_")) continue
            val json = prefs.getString(key, null) ?: continue
            val map = gson.fromJson(json, object : TypeToken<Map<String, Any>>() {}.type) ?: continue
            map["id"] = key.removePrefix("act_")
            result.add(map)
        }
        return result.sortedByDescending { it["ts"] as? Long ?: 0L }.take(50)
    }

    // ---------- Settings ----------
    fun saveSetting(key: String, value: String) {
        prefs.edit().putString("set_$key", value).apply()
    }

    fun getSetting(key: String): String? = prefs.getString("set_$key", null)

    fun deleteSetting(key: String) {
        prefs.edit().remove("set_$key").apply()
    }

    // ---------- LLM Provider Config ----------
    fun saveProviderConfig(providerId: String, apiKey: String, baseUrl: String, model: String) {
        prefs.edit().apply {
            putString("llm_provider", providerId)
            putString("llm_api_key", apiKey)
            putString("llm_base_url", baseUrl)
            putString("llm_model", model)
            apply()
        }
    }

    fun getProviderConfig(): Map<String, String> {
        return hashMapOf(
            "provider" to (prefs.getString("llm_provider", "openai") ?: "openai"),
            "apiKey" to (prefs.getString("llm_api_key", "") ?: ""),
            "baseUrl" to (prefs.getString("llm_base_url", "") ?: ""),
            "model" to (prefs.getString("llm_model", "") ?: "")
        )
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }
}
