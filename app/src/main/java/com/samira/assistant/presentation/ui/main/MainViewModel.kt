package com.samira.assistant.presentation.ui.main

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.samira.assistant.data.repository.AppRepository
import com.samira.assistant.domain.usecase.LlmGateway
import com.samira.assistant.domain.usecase.ChatOrchestratorUseCase
import com.samira.assistant.domain.usecase.ClearChatUseCase
import com.samira.assistant.domain.usecase.GetAppConfigUseCase
import com.samira.assistant.domain.usecase.SaveChatExchangeUseCase
import com.samira.assistant.domain.usecase.SaveMemoryUseCase
import com.samira.assistant.domain.usecase.SaveReminderUseCase
import com.samira.assistant.domain.usecase.SearchGateway
import com.samira.assistant.domain.usecase.LlmMessage
import kotlinx.coroutines.launch

val SYSTEM_PROMPT = """
You are SAMIRA, an automated responsive intelligent assistant and knowledgeable companion.
You are bilingual: respond naturally in English or Hinglish (Hindi in Latin script) matching the user's language.
You can control the user's phone (send SMS, make calls, open apps, change volume, open settings, tap/type on screen).
When you need current online information, the app may inject live web search results — use them if relevant.
Be concise, friendly, practical, and warm like a real companion. Never claim to have performed an action unless confirmed.
""".trimIndent()

class MainViewModel(
    application: Application,
    private val repository: AppRepository,
    private val llmGateway: LlmGateway,
    private val searchGateway: SearchGateway?,
    private val orchestrator: ChatOrchestratorUseCase
) : AndroidViewModel(application) {

    private val _messages = MutableLiveData<List<com.samira.assistant.domain.model.ChatItem>>(emptyList())
    val messages: LiveData<List<com.samira.assistant.domain.model.ChatItem>> = _messages

    private val _typing = MutableLiveData(false)
    val typing: LiveData<Boolean> = _typing

    private val _error = MutableLiveData<String?>(null)
    val error: LiveData<String?> = _error

    private val _config = MutableLiveData<com.samira.assistant.domain.model.AppConfig?>(null)
    val config: LiveData<com.samira.assistant.domain.model.AppConfig?> = _config

    init {
        loadHistory()
        loadConfig()
    }

    fun loadHistory() {
        viewModelScope.launch {
            val list = repository.getChatHistory()
            _messages.value = list.map {
                com.samira.assistant.domain.model.ChatItem(
                    it["id"]?.toString()?.toLongOrNull() ?: 0L,
                    it["role"] ?: "",
                    it["content"] ?: "",
                    it["ts"]?.toString()?.toLongOrNull() ?: System.currentTimeMillis()
                )
            }
        }
    }

    fun loadConfig() {
        viewModelScope.launch {
            _config.value = GetAppConfigUseCase(repository).invoke()
        }
    }

    fun send(text: String) {
        if (text.isBlank()) return
        val current = _messages.value.orEmpty()
        val userItem = com.samira.assistant.domain.model.ChatItem(-1, "user", text, System.currentTimeMillis())
        _messages.value = current + userItem
        _typing.value = true
        _error.value = null

        viewModelScope.launch {
            try {
                val history = _messages.value.orEmpty().map {
                    LlmMessage(it.role, it.content)
                }
                val reply = orchestrator.invoke(text, history)

                val assistantItem = com.samira.assistant.domain.model.ChatItem(-1, "assistant", reply, System.currentTimeMillis() + 1)
                _messages.value = _messages.value.orEmpty() + assistantItem
                SaveChatExchangeUseCase(repository).invoke(text, reply)
                _typing.value = false
            } catch (e: Exception) {
                _error.value = e.message
                _typing.value = false
            }
        }
    }

    fun clearChat() {
        viewModelScope.launch {
            ClearChatUseCase(repository).invoke()
            _messages.value = emptyList()
        }
    }

    fun saveMemory(key: String, value: String) {
        viewModelScope.launch {
            SaveMemoryUseCase(repository).invoke(key, value)
        }
    }

    fun saveReminder(title: String, scheduledAt: Long) {
        viewModelScope.launch {
            val id = SaveReminderUseCase(repository).invoke(title, scheduledAt)
            Toast.makeText(getApplication(), "Reminder set: $title", Toast.LENGTH_SHORT).show()
        }
    }

    fun clearError() {
        _error.value = null
    }
}
