package com.samira.assistant.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.*

class AppRepository(private val context: Context) {

    private const val PREFS_NAME = "samira_app"
    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val editor: SharedPreferences.Editor = prefs.edit()
    private val gson = Gson()

    companion object {
        @Volatile private var INSTANCE: AppRepository? = null

        fun getInstance(context: Context): AppRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AppRepository(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    // ---------- Chat ----------
    fun saveChatMessage(role: String, content: String) {
        val key = "chat_${System.currentTimeMillis()}"
        val json = gson.toJson(mapOf("role" to role, "content" to content, "ts" to System.currentTimeMillis()))
        editor.putString(key, json).apply()
    }

    fun getChatHistory(): List<Map<String, String>> {
        return prefs.all.keys
            .filter { it.startsWith("chat_") }
            .mapNotNull { key ->
                prefs.getString(key, null)?.let {
                    val map = gson.fromJson(it, object : TypeToken<Map<String, String>>() {}.type)
                    map?.let { it["ts"]?.let { ts -> Pair(it, ts.toLong()) } ?: null }?.let { (m, ts) ->
                        m + ("ts" to ts.toString())
                    }
                }
            }
            .sortedByDescending { it["ts"]?.toLongOrNull() ?: 0L }
            .take(50)
    }

    fun clearChat() {
        prefs.all.keys.filter { it.startsWith("chat_") }.forEach { editor.remove(it) }
        editor.apply()
    }

    // ---------- Memory ----------
    fun saveMemory(key: String, value: String) {
        editor.putString("mem_$key", value).apply()
    }

    fun getMemory(key: String): String? = prefs.getString("mem_$key", null)

    fun getAllMemory(): Map<String, String> {
        return prefs.all.keys
            .filter { it.startsWith("mem_") }
            .associate { key -> key.removePrefix("mem_") to prefs.getString(key, "")!! }
    }

    fun deleteMemory(key: String) {
        editor.remove("mem_$key").apply()
    }

    fun clearMemory() {
        prefs.all.keys.filter { it.startsWith("mem_") }.forEach { editor.remove(it) }
        editor.apply()
    }

    // ---------- Reminders ----------
    fun saveReminder(title: String, scheduledAt: Long): Long {
        val id = System.currentTimeMillis()
        editor.putString("rem_$id", gson.toJson(mapOf("title" to title, "at" to scheduledAt))).apply()
        return id
    }

    fun getPendingReminders(): List<Map<String, Any>> {
        return prefs.all.keys
            .filter { it.startsWith("rem_") }
            .mapNotNull { key ->
                prefs.getString(key, null)?.let {
                    gson.fromJson(it, object : TypeToken<Map<String, Any>>() {}.type)
                }?.let { map ->
                    map + ("id" to key.removePrefix("rem_"))
                }
            }
            .sortedByDescending { it["at"] as? Long ?: 0L }
    }

    fun markReminderCompleted(id: Long) {
        editor.remove("rem_$id").apply()
    }

    fun deleteReminder(id: Long) {
        editor.remove("rem_$id").apply()
    }

    // ---------- Device Actions ----------
    fun logDeviceAction(type: String, target: String, params: String): Long {
        val id = System.currentTimeMillis()
        editor.putString("act_$id", gson.toJson(mapOf("type" to type, "target" to target, "params" to params, "status" to "pending", "ts" to System.currentTimeMillis()))).apply()
        return id
    }

    fun markActionSuccess(id: Long) {
        val key = "act_$id"
        val json = prefs.getString(key, null) ?: return
        val map = gson.fromJson(json, object : TypeToken<Map<String, Any>>() {}.type) ?: return
        map["status"] = "success"
        editor.putString(key, gson.toJson(map)).apply()
    }

    fun markActionFailed(id: Long) {
        val key = "act_$id"
        val json = prefs.getString(key, null) ?: return
        val map = gson.fromJson(json, object : TypeToken<Map<String, Any>>() {}.type) ?: return
        map["status"] = "failed"
        editor.putString(key, gson.toJson(map)).apply()
    }

    fun getRecentActions(): List<Map<String, Any>> {
        return prefs.all.keys
            .filter { it.startsWith("act_") }
            .mapNotNull { key ->
                prefs.getString(key, null)?.let {
                    gson.fromJson(it, object : TypeToken<Map<String, Any>>() {}.type)
                }?.let { map ->
                    map + ("id" to key.removePrefix("act_"))
                }
            }
            .sortedByDescending { it["ts"] as? Long ?: 0L }
            .take(50)
    }

    // ---------- Settings ----------
    fun saveSetting(key: String, value: String) {
        editor.putString("set_$key", value).apply()
    }

    fun getSetting(key: String): String? = prefs.getString("set_$key", null)

    fun deleteSetting(key: String) {
        editor.remove("set_$key").apply()
    }

    // ---------- LLM Provider Config ----------
    fun saveProviderConfig(providerId: String, apiKey: String, baseUrl: String, model: String) {
        editor.putString("llm_provider", providerId)
            .putString("llm_api_key", apiKey)
            .putString("llm_base_url", baseUrl)
            .putString("llm_model", model)
            .apply()
    }

    fun getProviderConfig(): Map<String, String> {
        return mapOf(
            "provider" to prefs.getString("llm_provider", "openai"),
            "apiKey" to prefs.getString("llm_api_key", ""),
            "baseUrl" to prefs.getString("llm_base_url", ""),
            "model" to prefs.getString("llm_model", "")
        )
    }

    fun clearAll() {
        editor.clear().apply()
    }
}
