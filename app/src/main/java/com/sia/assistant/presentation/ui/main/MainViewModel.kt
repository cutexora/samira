package com.sia.assistant.presentation.ui.main

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.sia.assistant.data.repository.AppRepository
import com.sia.assistant.domain.model.AppConfig
import com.sia.assistant.domain.model.ChatItem
import com.sia.assistant.domain.model.LlmProvider
import com.sia.assistant.domain.usecase.ChatOrchestratorUseCase
import com.sia.assistant.domain.usecase.ClearChatUseCase
import com.sia.assistant.domain.usecase.GetAppConfigUseCase
import com.sia.assistant.domain.usecase.LlmGateway
import com.sia.assistant.domain.usecase.LlmMessage
import com.sia.assistant.domain.usecase.SaveChatExchangeUseCase
import com.sia.assistant.domain.usecase.SaveMemoryUseCase
import com.sia.assistant.domain.usecase.SaveReminderUseCase
import com.sia.assistant.domain.usecase.SearchGateway
import kotlinx.coroutines.launch

val SYSTEM_PROMPT = """
You are SIA, a premium, responsive, intelligent AI companion.
You are bilingual: respond naturally in English or Hinglish (Hindi in Latin script) matching the user's language.
You can help with daily questions, planning, writing, coding, reminders, memory, and device control.
When live web search results are provided, use them concisely and accurately.
Be warm, practical, clear, and concise like a real flagship assistant. Never claim to have performed a device action unless confirmed.
""".trimIndent()

class MainViewModel(
    application: Application,
    private val repository: AppRepository,
    private val llmGateway: LlmGateway,
    private val searchGateway: SearchGateway?
) : AndroidViewModel(application) {

    private val _messages = MutableLiveData<List<ChatItem>>(emptyList())
    val messages: LiveData<List<ChatItem>> = _messages

    private val _typing = MutableLiveData(false)
    val typing: LiveData<Boolean> = _typing

    private val _error = MutableLiveData<String?>(null)
    val error: LiveData<String?> = _error

    private val _config = MutableLiveData<AppConfig?>(null)
    val config: LiveData<AppConfig?> = _config

    private val _providerSubtitle = MutableLiveData("Online")
    val providerSubtitle: LiveData<String> = _providerSubtitle

    private val _speakEvent = MutableLiveData<String?>(null)
    val speakEvent: LiveData<String?> = _speakEvent

    init {
        loadHistory()
        loadConfig()
    }

    fun loadHistory() {
        viewModelScope.launch {
            val list = repository.getChatHistory()
            _messages.value = list.map {
                ChatItem(
                    it["id"]?.toLongOrNull() ?: 0L,
                    it["role"] ?: "",
                    it["content"] ?: "",
                    it["ts"]?.toLongOrNull() ?: System.currentTimeMillis()
                )
            }
        }
    }

    fun loadConfig() {
        viewModelScope.launch {
            _config.value = GetAppConfigUseCase(repository).invoke()
            val map = repository.getProviderConfig()
            val provider = LlmProvider.fromId(map["provider"] ?: LlmProvider.OPENAI.id)
            val model = map["model"] ?: LlmProvider.defaultModel(provider)
            val hasKey = (map["apiKey"] ?: "").isNotBlank() || provider == LlmProvider.OLLAMA
            _providerSubtitle.value = if (hasKey) {
                "${provider.displayName} · $model"
            } else {
                "Tap Settings to add API key"
            }
        }
    }

    fun isAutoSpeakEnabled(): Boolean = repository.getBoolean("auto_speak", false)

    fun setAutoSpeakEnabled(enabled: Boolean) {
        repository.saveBoolean("auto_speak", enabled)
    }

    fun send(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val now = System.currentTimeMillis()
        val current = _messages.value.orEmpty()
        val userItem = ChatItem(now, "user", clean, now)
        _messages.value = current + userItem
        _typing.value = true
        _error.value = null

        viewModelScope.launch {
            try {
                // Inject persisted memories into system prompt so SIA remembers facts
                val memories = repository.getAllMemory()
                val enrichedPrompt = if (memories.isNotEmpty()) {
                    val memBlock = memories.entries.joinToString("\n") { "- ${it.key}: ${it.value}" }
                    "$SYSTEM_PROMPT\n\nSaved facts about the user:\n$memBlock"
                } else {
                    SYSTEM_PROMPT
                }
                val orchestrator = ChatOrchestratorUseCase(llmGateway, searchGateway, enrichedPrompt)
                val history = current.map { LlmMessage(it.role, it.content) }
                val reply = orchestrator.invoke(clean, history)

                val replyTs = System.currentTimeMillis()
                val assistantItem = ChatItem(replyTs, "assistant", reply, replyTs)
                _messages.value = _messages.value.orEmpty() + assistantItem
                SaveChatExchangeUseCase(repository).invoke(clean, reply)
                _typing.value = false

                if (isAutoSpeakEnabled() && !reply.startsWith("Error:")) {
                    _speakEvent.value = reply
                }
            } catch (e: Exception) {
                _error.value = e.message?.takeIf { it.isNotBlank() } ?: "Something went wrong (${e.javaClass.simpleName})"
                _typing.value = false
            }
        }
    }

    fun clearSpeakEvent() {
        _speakEvent.value = null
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
            SaveReminderUseCase(repository).invoke(title, scheduledAt)
            Toast.makeText(getApplication(), "Reminder set: $title", Toast.LENGTH_SHORT).show()
        }
    }

    fun clearError() {
        _error.value = null
    }
}
