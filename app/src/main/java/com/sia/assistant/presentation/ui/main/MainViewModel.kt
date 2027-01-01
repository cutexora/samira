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
import com.sia.assistant.domain.usecase.ClearChatUseCase
import com.sia.assistant.domain.usecase.GetAppConfigUseCase
import com.sia.assistant.domain.usecase.SaveChatExchangeUseCase
import com.sia.assistant.domain.usecase.SaveMemoryUseCase
import com.sia.assistant.domain.usecase.SaveReminderUseCase
import com.sia.assistant.network.DeepSeekClient
import kotlinx.coroutines.launch

val SYSTEM_PROMPT = """
You are SIA, a premium, warm, intelligent AI companion living on the user's phone.
You are bilingual: respond naturally in English or Hinglish (Hindi in Latin script) matching the user's language.
You can help with daily questions, planning, writing, coding, reminders, memory, and device control.
When live web search results are provided, use them concisely and accurately.
Be warm, practical, clear, and concise like a real flagship assistant. Never claim to have performed a device action unless confirmed.
""".trimIndent()

class MainViewModel(
    application: Application,
    private val repository: AppRepository,
    private val deepSeek: DeepSeekClient
) : AndroidViewModel(application) {

    private val _messages = MutableLiveData<List<ChatItem>>(emptyList())
    val messages: LiveData<List<ChatItem>> = _messages

    private val _typing = MutableLiveData(false)
    val typing: LiveData<Boolean> = _typing

    private val _error = MutableLiveData<String?>(null)
    val error: LiveData<String?> = _error

    private val _config = MutableLiveData<AppConfig?>(null)
    val config: LiveData<AppConfig?> = _config

    private val _providerSubtitle = MutableLiveData("Tap here to login with DeepSeek")
    val providerSubtitle: LiveData<String> = _providerSubtitle

    private val _speakEvent = MutableLiveData<String?>(null)
    val speakEvent: LiveData<String?> = _speakEvent

    private val _loginNeeded = MutableLiveData(false)
    val loginNeeded: LiveData<Boolean> = _loginNeeded

    private var sending = false
    private var validatingToken = false
    private var lastInvalidToken: String? = null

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
            val tok = deepSeek.token()
            if (tok.isBlank()) {
                _providerSubtitle.value = "Tap here to login with DeepSeek"
                return@launch
            }
            _providerSubtitle.value = when {
                repository.getBoolean("thinking_enabled", false) -> "DeepSeek · DeepThink"
                else -> "DeepSeek · Instant"
            }
            // Verify the saved token once (per token value) so we never sit on a dead login
            if (!validatingToken && tok != lastInvalidToken) {
                validatingToken = true
                val ok = deepSeek.checkToken(tok)
                validatingToken = false
                if (ok == false) {
                    lastInvalidToken = tok
                    deepSeek.logout()
                    _providerSubtitle.value = "Login expired — tap here to login"
                    _loginNeeded.value = true
                }
            }
        }
    }

    fun consumeLoginNeeded() {
        _loginNeeded.value = false
    }

    fun isAutoSpeakEnabled(): Boolean = repository.getBoolean("auto_speak", false)

    fun setAutoSpeakEnabled(enabled: Boolean) {
        repository.saveBoolean("auto_speak", enabled)
    }

    fun send(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || sending) return
        sending = true
        val now = System.currentTimeMillis()
        val current = _messages.value.orEmpty()
        val userItem = ChatItem(now, "user", clean, now)
        val aiTs = now + 1
        val placeholder = ChatItem(aiTs, "assistant", "", aiTs)
        _messages.value = current + userItem + placeholder
        _typing.value = true
        _error.value = null

        viewModelScope.launch {
            val streamBuf = StringBuilder()
            try {
                // Inject persisted memories right into the prompt so SIA remembers facts
                val memories = repository.getAllMemory()
                val prompt = if (memories.isNotEmpty()) {
                    val memBlock = memories.entries.joinToString("\n") { "- ${it.key}: ${it.value}" }
                    "$SYSTEM_PROMPT\n\nSaved facts about the user:\n$memBlock\n\nUser: $clean"
                } else {
                    "$SYSTEM_PROMPT\n\nUser: $clean"
                }
                val thinking = repository.getBoolean("thinking_enabled", false)
                val search = repository.getBoolean("web_search_enabled", false)

                val reply = deepSeek.chatStream(prompt, thinking, search) { delta ->
                    streamBuf.append(delta)
                    val snapshot = streamBuf.toString()
                    val updated = _messages.value.orEmpty().map {
                        if (it.id == aiTs) it.copy(content = snapshot) else it
                    }
                    _messages.postValue(updated)
                }

                val finalText = reply.ifBlank { streamBuf.toString() }
                if (finalText.isBlank()) {
                    throw IllegalStateException("DeepSeek returned an empty reply")
                }

                val doneTs = System.currentTimeMillis()
                _messages.value = _messages.value.orEmpty().map {
                    if (it.id == aiTs) it.copy(content = finalText, timestamp = doneTs) else it
                }
                SaveChatExchangeUseCase(repository).invoke(clean, finalText)
                _typing.value = false

                if (isAutoSpeakEnabled()) {
                    _speakEvent.value = finalText
                }
            } catch (e: DeepSeekClient.TokenExpiredException) {
                deepSeek.logout()
                removeOrMarkPartial(aiTs, streamBuf.toString())
                _error.value = "DeepSeek login expired — please login again"
                _loginNeeded.value = true
                _providerSubtitle.value = "Login expired — tap here to login"
                _typing.value = false
            } catch (e: Exception) {
                val partial = streamBuf.toString()
                val currentList = _messages.value.orEmpty()
                _messages.value = if (partial.isBlank()) {
                    currentList.filterNot { it.id == aiTs }
                } else {
                    currentList.map {
                        if (it.id == aiTs) it.copy(content = partial + "\n\n[interrupted]") else it
                    }
                }
                _error.value = e.message?.takeIf { it.isNotBlank() }
                    ?: "Something went wrong (${e.javaClass.simpleName})"
                _typing.value = false
            } finally {
                sending = false
            }
        }
    }

    private fun removeOrMarkPartial(aiTs: Long, partial: String) {
        val currentList = _messages.value.orEmpty()
        _messages.value = if (partial.isBlank()) {
            currentList.filterNot { it.id == aiTs }
        } else {
            currentList.map {
                if (it.id == aiTs) it.copy(content = partial + "\n\n[interrupted]") else it
            }
        }
    }

    fun clearSpeakEvent() {
        _speakEvent.value = null
    }

    fun clearChat() {
        viewModelScope.launch {
            ClearChatUseCase(repository).invoke()
            deepSeek.clearSession()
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
