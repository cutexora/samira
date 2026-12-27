package com.samira.assistant.data.local

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.samira.assistant.domain.model.ChatMessage
import com.samira.assistant.domain.model.DeviceActionItem
import com.samira.assistant.domain.model.MemoryItem
import com.samira.assistant.domain.model.ReminderItem
import java.io.File
import java.lang.reflect.Type

/** Simple JSON file-based storage. Replaces Room for zero-annotation-processing simplicity. */
class JsonStore(private val context: Context) {

    private val gson = Gson()
    private val filesDir: File = context.filesDir

    private val CHAT_FILE = "chat_messages.json"
    private val MEMORY_FILE = "user_memory.json"
    private val REMINDER_FILE = "reminders.json"
    private val ACTION_FILE = "device_actions.json"

    private fun <T> readList(filename: String, type: Type): List<T> {
        val file = File(filesDir, filename)
        if (!file.exists()) return emptyList()
        val json = file.readText()
        return gson.fromJson(json, type) ?: emptyList()
    }

    private fun <T> writeList(filename: String, list: List<T>) {
        val file = File(filesDir, filename)
        val json = gson.toJson(list)
        file.writeText(json)
    }

    // Chat
    fun getChatHistory(): List<ChatMessage> {
        val type = object : TypeToken<List<ChatMessage>>() {}.type
        return readList(CHAT_FILE, type)
    }

    fun saveChatExchange(userText: String, assistantText: String) {
        val list = getChatHistory()
        val now = System.currentTimeMillis()
        val updated = list + listOf(
            ChatMessage(list.size + 1, "user", userText, now),
            ChatMessage(list.size + 2, "assistant", assistantText, now + 1)
        )
        // Keep last 100 messages
        val trimmed = if (updated.size > 100) updated.subList(updated.size - 100, updated.size) else updated
        writeList(CHAT_FILE, trimmed)
    }

    fun clearChat() {
        writeList(CHAT_FILE, emptyList())
    }

    // Memory
    fun getAllMemory(): List<MemoryItem> {
        val type = object : TypeToken<List<MemoryItem>>() {}.type
        return readList(MEMORY_FILE, type)
    }

    fun saveMemory(key: String, value: String) {
        val list = getAllMemory()
        val updated = list.filter { it.key != key } + MemoryItem(key, value, System.currentTimeMillis())
        writeList(MEMORY_FILE, updated)
    }

    fun getMemory(key: String): String? {
        return getAllMemory().firstOrNull { it.key == key }?.value
    }

    fun deleteMemory(key: String) {
        val list = getAllMemory()
        writeList(MEMORY_FILE, list.filter { it.key != key })
    }

    // Reminders
    fun getAllReminders(): List<ReminderItem> {
        val type = object : TypeToken<List<ReminderItem>>() {}.type
        return readList(REMINDER_FILE, type)
    }

    fun saveReminder(title: String, scheduledAt: Long): Long {
        val list = getAllReminders()
        val id = (list.maxByOrNull { it.id }?.id ?: 0) + 1
        val updated = list + ReminderItem(id, title, scheduledAt, false, System.currentTimeMillis())
        writeList(REMINDER_FILE, updated)
        return id
    }

    fun markReminderCompleted(id: Long) {
        val list = getAllReminders()
        val updated = list.map { if (it.id == id) it.copy(isCompleted = true) else it }
        writeList(REMINDER_FILE, updated)
    }

    fun deleteReminder(id: Long) {
        val list = getAllReminders()
        writeList(REMINDER_FILE, list.filter { it.id != id })
    }

    // Device Actions
    fun getRecentActions(): List<DeviceActionItem> {
        val type = object : TypeToken<List<DeviceActionItem>>() {}.type
        return readList(ACTION_FILE, type)
    }

    fun saveDeviceAction(type: String, target: String, params: String): Long {
        val list = getRecentActions()
        val id = (list.maxByOrNull { it.id }?.id ?: 0) + 1
        val updated = list + DeviceActionItem(id, type, target, params, "pending", System.currentTimeMillis())
        writeList(ACTION_FILE, updated)
        return id
    }

    fun markActionSuccess(id: Long) {
        val list = getRecentActions()
        val updated = list.map { if (it.id == id) it.copy(status = "success") else it }
        writeList(ACTION_FILE, updated)
    }

    fun markActionFailed(id: Long) {
        val list = getRecentActions()
        val updated = list.map { if (it.id == id) it.copy(status = "failed") else it }
        writeList(ACTION_FILE, updated)
    }
}
