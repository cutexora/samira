package com.samira.assistant.data.repository

import android.content.Context
import com.samira.assistant.data.dao.AppDao.ChatDao
import com.samira.assistant.data.dao.AppDao.MemoryDao
import com.samira.assistant.data.dao.AppDao.ReminderDao
import com.samira.assistant.data.dao.AppDao.ActionDao
import com.samira.assistant.data.dao.AppDao.SettingDao
import com.samira.assistant.data.local.AppDatabase
import com.samira.assistant.data.model.ChatMessageEntity
import com.samira.assistant.data.model.DeviceActionEntity
import com.samira.assistant.data.model.MemoryEntity
import com.samira.assistant.data.model.ReminderEntity
import com.samira.assistant.data.model.SettingEntity
import kotlinx.coroutines.flow.Flow

class AppRepository(
    private val chatDao: ChatDao,
    private val memoryDao: MemoryDao,
    private val reminderDao: ReminderDao,
    private val actionDao: ActionDao,
    private val settingDao: SettingDao
) {

    companion object {
        @Volatile private var INSTANCE: AppRepository? = null

        fun getInstance(context: Context): AppRepository {
            return INSTANCE ?: synchronized(this) {
                val db = AppDatabase.getInstance(context)
                INSTANCE = AppRepository(
                    db.chatDao(),
                    db.memoryDao(),
                    db.reminderDao(),
                    db.actionDao(),
                    db.settingDao()
                )
                INSTANCE!!
            }
        }
    }

    // Chat
    fun getChatHistory(): Flow<List<ChatMessageEntity>> = chatDao.getAll()
    suspend fun getRecentChat(): List<ChatMessageEntity> = chatDao.getRecent()
    suspend fun insertMessage(role: String, content: String): Long =
        chatDao.insert(ChatMessageEntity(role = role, content = content))
    suspend fun insertExchange(userText: String, assistantText: String) =
        chatDao.insertUserAndReply(userText, assistantText)
    suspend fun clearChat() = chatDao.clearAll()

    // Memory
    suspend fun saveMemory(key: String, value: String) =
        memoryDao.upsert(MemoryEntity(key = key, value = value))
    suspend fun getMemory(key: String): String? = memoryDao.getValue(key)
    suspend fun getAllMemory(): List<MemoryEntity> = memoryDao.getAll()
    suspend fun deleteMemory(key: String) = memoryDao.delete(key)
    suspend fun clearMemory() = memoryDao.clearAll()

    // Reminders
    fun getPendingReminders(): Flow<List<ReminderEntity>> = reminderDao.getPending()
    suspend fun insertReminder(title: String, scheduledAt: Long): Long =
        reminderDao.insert(ReminderEntity(title = title, scheduledAt = scheduledAt))
    suspend fun markReminderCompleted(id: Long) = reminderDao.markCompleted(id)
    suspend fun deleteReminder(id: Long) = reminderDao.delete(id)
    suspend fun getAllReminders(): List<ReminderEntity> = reminderDao.getAll()

    // Device Actions
    suspend fun insertDeviceAction(type: String, target: String, params: String): Long =
        actionDao.insert(DeviceActionEntity(actionType = type, target = target, parameters = params))
    suspend fun markActionSuccess(id: Long) = actionDao.markSuccess(id)
    suspend fun markActionFailed(id: Long) = actionDao.markFailed(id)
    suspend fun getRecentActions(): List<DeviceActionEntity> = actionDao.getRecent()

    // Settings
    suspend fun saveSetting(key: String, value: String) =
        settingDao.upsert(SettingEntity(key = key, value = value))
    suspend fun getSetting(key: String): String? = settingDao.getValue(key)
    suspend fun deleteSetting(key: String) = settingDao.delete(key)

    // LLM Provider Config
    suspend fun saveProviderConfig(config: com.samira.assistant.domain.model.LlmProviderConfig) {
        saveSetting("llm_provider", config.provider.id)
        saveSetting("llm_api_key", config.apiKey)
        saveSetting("llm_base_url", config.baseUrl)
        saveSetting("llm_model", config.model)
    }

    suspend fun getProviderConfig(): com.samira.assistant.domain.model.LlmProviderConfig {
        val providerId = getSetting("llm_provider") ?: "openai"
        val provider = com.samira.assistant.domain.model.LlmProvider.fromId(providerId)
        return com.samira.assistant.domain.model.LlmProviderConfig(
            provider = provider,
            apiKey = getSetting("llm_api_key") ?: "",
            baseUrl = getSetting("llm_base_url") ?: provider.defaultBaseUrl(),
            model = getSetting("llm_model") ?: provider.defaultModel()
        )
    }
}
