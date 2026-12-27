package com.samira.assistant.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.samira.assistant.domain.model.LlmProvider
import java.util.concurrent.atomic.AtomicLong

class AppRepository(private val context: Context) {

    companion object {
        const val PREFS_NAME = "samira_app"

        @Volatile private var INSTANCE: AppRepository? = null

        fun getInstance(context: Context): AppRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AppRepository(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    private val gson = Gson()
    private val seq = AtomicLong(0L)

    private fun uniqueKey(prefix: String, ts: Long = System.currentTimeMillis()): String {
        val id = ts * 1000L + (seq.incrementAndGet() % 1000L)
        return "${prefix}_$id"
    }

    // ---------- Chat ----------
    fun saveChatMessage(role: String, content: String): Long {
        val ts = System.currentTimeMillis()
        val id = ts * 1000L + (seq.incrementAndGet() % 1000L)
        val key = "chat_$id"
        val map = hashMapOf<String, Any>(
            "id" to id,
            "role" to role,
            "content" to content,
            "ts" to ts
        )
        prefs.edit().putString(key, gson.toJson(map)).apply()
        return id
    }

    fun getChatHistory(): List<Map<String, String>> {
        val type = object : TypeToken<Map<String, Any>>() {}.type
        val result = mutableListOf<Map<String, String>>()
        for (key in prefs.all.keys) {
            if (!key.startsWith("chat_")) continue
            val json = prefs.getString(key, null) ?: continue
            val map: Map<String, Any> = runCatching {
                gson.fromJson<Map<String, Any>>(json, type)
            }.getOrNull() ?: continue
            val idVal = (map["id"] as? Number)?.toLong()
                ?: key.removePrefix("chat_").toLongOrNull()
                ?: 0L
            val tsVal = (map["ts"] as? Number)?.toLong() ?: 0L
            val entry = hashMapOf(
                "id" to idVal.toString(),
                "role" to (map["role"]?.toString() ?: ""),
                "content" to (map["content"]?.toString() ?: ""),
                "ts" to tsVal.toString()
            )
            result.add(entry)
        }
        return result
            .sortedWith(compareBy<Map<String, String>>(
                { it["ts"]?.toLongOrNull() ?: 0L },
                { it["id"]?.toLongOrNull() ?: 0L }
            ))
            .takeLast(100)
    }

    fun clearChat() {
        prefs.edit().apply {
            for (key in prefs.all.keys.toList()) {
                if (key.startsWith("chat_")) remove(key)
            }
            apply()
        }
    }

    // ---------- Memory ----------
    fun saveMemory(key: String, value: String) {
        val cleanKey = key.trim()
        if (cleanKey.isEmpty()) return
        prefs.edit().putString("mem_$cleanKey", value.trim()).apply()
    }

    fun getMemory(key: String): String? = prefs.getString("mem_${key.trim()}", null)

    fun getAllMemory(): Map<String, String> {
        val result = linkedMapOf<String, String>()
        for (key in prefs.all.keys.sorted()) {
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
            for (key in prefs.all.keys.toList()) {
                if (key.startsWith("mem_")) remove(key)
            }
            apply()
        }
    }

    // ---------- Reminders ----------
    fun saveReminder(title: String, scheduledAt: Long): Long {
        val now = System.currentTimeMillis()
        val id = now + (seq.incrementAndGet() % 100L)
        val map = hashMapOf<String, Any>(
            "title" to title.trim(),
            "at" to scheduledAt,
            "isCompleted" to false,
            "createdAt" to now
        )
        prefs.edit().putString("rem_$id", gson.toJson(map)).apply()
        return id
    }

    fun getPendingReminders(): List<Map<String, Any>> {
        val type = object : TypeToken<MutableMap<String, Any>>() {}.type
        val result = mutableListOf<Map<String, Any>>()
        for (key in prefs.all.keys) {
            if (!key.startsWith("rem_")) continue
            val json = prefs.getString(key, null) ?: continue
            val map: MutableMap<String, Any> = runCatching {
                gson.fromJson<MutableMap<String, Any>>(json, type)
            }.getOrNull() ?: continue
            map["id"] = key.removePrefix("rem_")
            result.add(map)
        }
        return result.sortedBy { (it["at"] as? Number)?.toLong() ?: Long.MAX_VALUE }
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
        val key = uniqueKey("act", id)
        val map = hashMapOf<String, Any>(
            "type" to type,
            "target" to target,
            "params" to params,
            "status" to "pending",
            "ts" to id
        )
        prefs.edit().putString(key, gson.toJson(map)).apply()
        return id
    }

    fun markActionSuccess(id: Long) {
        updateActionStatus(id, "success")
    }

    fun markActionFailed(id: Long) {
        updateActionStatus(id, "failed")
    }

    private fun updateActionStatus(id: Long, status: String) {
        val type = object : TypeToken<MutableMap<String, Any>>() {}.type
        val key = prefs.all.keys.firstOrNull { it.startsWith("act_${id}") } ?: "act_$id"
        val json = prefs.getString(key, null) ?: return
        val map: MutableMap<String, Any> = runCatching {
            gson.fromJson<MutableMap<String, Any>>(json, type)
        }.getOrNull() ?: return
        map["status"] = status
        prefs.edit().putString(key, gson.toJson(map)).apply()
    }

    fun getRecentActions(): List<Map<String, Any>> {
        val type = object : TypeToken<MutableMap<String, Any>>() {}.type
        val result = mutableListOf<Map<String, Any>>()
        for (key in prefs.all.keys) {
            if (!key.startsWith("act_")) continue
            val json = prefs.getString(key, null) ?: continue
            val map: MutableMap<String, Any> = runCatching {
                gson.fromJson<MutableMap<String, Any>>(json, type)
            }.getOrNull() ?: continue
            map["id"] = key.removePrefix("act_")
            result.add(map)
        }
        return result.sortedByDescending { (it["ts"] as? Number)?.toLong() ?: 0L }.take(50)
    }

    // ---------- Settings ----------
    fun saveSetting(key: String, value: String) {
        prefs.edit().putString("set_$key", value).apply()
    }

    fun getSetting(key: String): String? = prefs.getString("set_$key", null)

    fun saveBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean("flag_$key", value).apply()
    }

    fun getBoolean(key: String, default: Boolean = false): Boolean =
        prefs.getBoolean("flag_$key", default)

    fun deleteSetting(key: String) {
        prefs.edit().remove("set_$key").apply()
    }

    // ---------- LLM Provider Config ----------
    fun saveProviderConfig(providerId: String, apiKey: String, baseUrl: String, model: String) {
        val provider = LlmProvider.fromId(providerId)
        prefs.edit().apply {
            putString("llm_provider", provider.id)
            putString("llm_api_key", apiKey.trim())
            putString("llm_base_url", baseUrl.trim().ifEmpty { LlmProvider.defaultBaseUrl(provider) })
            putString("llm_model", model.trim().ifEmpty { LlmProvider.defaultModel(provider) })
            apply()
        }
    }

    fun getProviderConfig(): Map<String, String> {
        val providerId = prefs.getString("llm_provider", LlmProvider.OPENAI.id) ?: LlmProvider.OPENAI.id
        val provider = LlmProvider.fromId(providerId)
        val baseUrl = (prefs.getString("llm_base_url", "") ?: "").ifBlank {
            LlmProvider.defaultBaseUrl(provider)
        }
        val model = (prefs.getString("llm_model", "") ?: "").ifBlank {
            LlmProvider.defaultModel(provider)
        }
        return hashMapOf(
            "provider" to provider.id,
            "apiKey" to (prefs.getString("llm_api_key", "") ?: ""),
            "baseUrl" to baseUrl,
            "model" to model
        )
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }
}
