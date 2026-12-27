package com.samira.assistant.domain.usecase

import com.samira.assistant.data.repository.AppRepository

/** Save a key-value memory item the assistant should remember. */
class SaveMemoryUseCase(private val repository: AppRepository) {
    suspend fun invoke(key: String, value: String) {
        repository.saveMemory(key, value)
    }
}

/** Get a memory value by key. */
class GetMemoryUseCase(private val repository: AppRepository) {
    suspend fun invoke(key: String): String? {
        return repository.getMemory(key)
    }
}

/** Get all stored memories. */
class GetAllMemoriesUseCase(private val repository: AppRepository) {
    suspend fun invoke(): List<com.samira.assistant.domain.model.MemoryItem> {
        return repository.getAllMemory().map {
            com.samira.assistant.domain.model.MemoryItem(it.key, it.value, 0L)
        }
    }
}

/** Save a reminder with a scheduled time. */
class SaveReminderUseCase(private val repository: AppRepository) {
    suspend fun invoke(title: String, scheduledAt: Long): Long {
        return repository.saveReminder(title, scheduledAt)
    }
}

/** Get pending reminders as a flow. */
class GetPendingRemindersUseCase(private val repository: AppRepository) {
    fun invoke(): List<com.samira.assistant.domain.model.ReminderItem> {
        return repository.getPendingReminders().map {
            com.samira.assistant.domain.model.ReminderItem(
                it["id"]?.toString()?.toLongOrNull() ?: 0L,
                it["title"]?.toString() ?: "",
                it["at"]?.toString()?.toLongOrNull() ?: 0L,
                it["isCompleted"] as? Boolean ?: false,
                it["createdAt"]?.toString()?.toLongOrNull() ?: 0L
            )
        }
    }
}

/** Mark a reminder as completed. */
class CompleteReminderUseCase(private val repository: AppRepository) {
    suspend fun invoke(id: Long) {
        repository.markReminderCompleted(id)
    }
}

/** Log a device action performed by the assistant. */
class LogDeviceActionUseCase(private val repository: AppRepository) {
    suspend fun invoke(type: String, target: String, params: String): Long {
        return repository.logDeviceAction(type, target, params)
    }
}

/** Get chat history as a list. */
class GetChatHistoryUseCase(private val repository: AppRepository) {
    fun invoke(): List<com.samira.assistant.domain.model.ChatItem> {
        return repository.getChatHistory().map {
            com.samira.assistant.domain.model.ChatItem(
                it["id"]?.toString()?.toLongOrNull() ?: 0L,
                it["role"] ?: "",
                it["content"] ?: "",
                it["ts"]?.toString()?.toLongOrNull() ?: 0L
            )
        }
    }
}

/** Save a chat exchange (user + assistant). */
class SaveChatExchangeUseCase(private val repository: AppRepository) {
    suspend fun invoke(userText: String, assistantText: String) {
        repository.saveChatMessage("user", userText)
        repository.saveChatMessage("assistant", assistantText)
    }
}

/** Clear all chat history. */
class ClearChatUseCase(private val repository: AppRepository) {
    suspend fun invoke() {
        repository.clearChat()
    }
}

/** Get app config from repository/settings. */
class GetAppConfigUseCase(private val repository: AppRepository) {
    suspend fun invoke(): com.samira.assistant.domain.model.AppConfig {
        val config = repository.getProviderConfig()
        return com.samira.assistant.domain.model.AppConfig(
            config["apiKey"] ?: "",
            config["baseUrl"] ?: "https://api.openai.com/v1",
            config["model"] ?: "gpt-4o-mini",
            repository.getSetting("search_api_key") ?: "",
            repository.getSetting("search_base_url") ?: "https://api.serpapi.com/search",
            true, 0, "bilingual"
        )
    }
}

/** Save app config values. */
class SaveAppConfigUseCase(private val repository: AppRepository) {
    suspend fun invoke(config: com.samira.assistant.domain.model.AppConfig) {
        repository.saveSetting("llm_api_key", config.llmApiKey)
        repository.saveSetting("llm_base_url", config.llmBaseUrl)
        repository.saveSetting("llm_model", config.llmModel)
        repository.saveSetting("search_api_key", config.searchApiKey)
        repository.saveSetting("search_base_url", config.searchBaseUrl)
    }
}
