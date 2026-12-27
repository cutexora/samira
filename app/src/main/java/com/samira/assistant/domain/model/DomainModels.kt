package com.samira.assistant.data.model

data class ChatMessage(
    val id: Long,
    val role: String, // "user" | "assistant"
    val content: String,
    val timestamp: Long
)

data class MemoryItem(
    val key: String,
    val value: String,
    val updatedAt: Long
)

data class ReminderItem(
    val id: Long,
    val title: String,
    val scheduledAt: Long,
    val isCompleted: Boolean,
    val createdAt: Long
)

data class DeviceActionItem(
    val id: Long,
    val actionType: String,
    val target: String,
    val parameters: String,
    val status: String,
    val executedAt: Long
)

data class AppConfig(
    val llmApiKey: String,
    val llmBaseUrl: String,
    val llmModel: String,
    val searchApiKey: String,
    val searchBaseUrl: String,
    val voiceEnabled: Boolean,
    val themeMode: Int,
    val language: String
)

data class PhoneActionResult(
    val success: Boolean,
    val message: String
)

data class SearchResult(
    val title: String,
    val link: String,
    val snippet: String
)
