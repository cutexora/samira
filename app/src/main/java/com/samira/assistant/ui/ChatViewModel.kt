package com.samira.assistant.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.samira.assistant.ai.Orchestrator
import com.samira.assistant.data.AppDatabase
import com.samira.assistant.data.SettingsStore
import kotlinx.coroutines.launch

data class ChatUi(val text: String, val isUser: Boolean)

class ChatViewModel(app: Application) : AndroidViewModel(app) {
    private val db = AppDatabase.get(app)
    private val settings = SettingsStore(app)
    private val orchestrator = Orchestrator(app, settings, db)

    private val _messages = MutableLiveData<List<ChatUi>>(emptyList())
    val messages: LiveData<List<ChatUi>> = _messages

    private val _typing = MutableLiveData(false)
    val typing: LiveData<Boolean> = _typing

    init {
        viewModelScope.launch {
            _messages.value = db.messageDao().recentList().reversed().map { ChatUi(it.text, it.role == "user") }
        }
    }

    fun send(text: String) {
        if (text.isBlank()) return
        val current = _messages.value.orEmpty() + ChatUi(text, true)
        _messages.value = current
        _typing.value = true
        viewModelScope.launch {
            val reply = try {
                orchestrator.respond(text)
            } catch (e: Exception) {
                "Error: ${e.message}"
            }
            _typing.value = false
            _messages.value = _messages.value.orEmpty() + ChatUi(reply, false)
        }
    }
}
