package com.samira.assistant.ai

import android.content.Context
import com.samira.assistant.data.AppDatabase
import com.samira.assistant.data.SettingsStore
import com.samira.assistant.network.Network
import com.samira.assistant.network.ChatMessage
import com.samira.assistant.network.SearchHit
import com.samira.assistant.phone.PhoneController
import com.samira.assistant.util.ScreenAutomation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.regex.Pattern

/**
 * SAMIRA brain: interprets user text (voice or typed), executes phone/tasks actions,
 * optionally enriches with live web search, and answers via the configured cloud LLM.
 */
class Orchestrator(
    private val context: Context,
    private val settings: SettingsStore,
    private val db: AppDatabase
) {
    private val msgDao get() = db.messageDao()
    private val memoryDao get() = db.memoryDao()
    private val taskDao get() = db.taskDao()

    suspend fun respond(userText: String): String = withContext(Dispatchers.IO) {
        val recent = msgDao.recentList()
        msgDao.insert(com.samira.assistant.data.MessageEntity(role = "user", text = userText))

        val action = parseAction(userText)
        when (action) {
            is Action.Sms -> {
                val ok = PhoneController.sendSms(context, action.to, action.body)
                val reply = if (ok) "SMS bhej diya to $action.to." else "SMS bhej nahi paaya (permission/device)."
                saveAssistant(reply)
                reply
            }
            is Action.Call -> {
                val ok = PhoneController.call(context, action.number)
                val reply = if (ok) "Call shuru karta hoon $action.number." else "Call nahi ho paya (permission)."
                saveAssistant(reply)
                reply
            }
            is Action.OpenApp -> {
                val ok = PhoneController.openApp(context, action.name)
                val reply = if (ok) "$action.name khol diya." else "App nahi mila: ${action.name}"
                saveAssistant(reply)
                reply
            }
            is Action.Volume -> {
                val ok = PhoneController.volume(context, action.direction, action.level)
                val reply = if (ok) "Volume badla." else "Volume set nahi ho paya."
                saveAssistant(reply)
                reply
            }
            is Action.Settings -> {
                val ok = PhoneController.openSettings(context, action.kind)
                val reply = if (ok) "${action.kind} settings khula." else "Settings khola nahi jaa paaya."
                saveAssistant(reply)
                reply
            }
            is Action.Tap -> {
                val ok = ScreenAutomation.tap(action.text)
                val reply = if (ok) "Screen pe tap karta hoon: ${action.text}" else "Screen automation available nahi (Accessibility enable karo)."
                saveAssistant(reply)
                reply
            }
            is Action.Type -> {
                val ok = ScreenAutomation.type(action.text)
                val reply = if (ok) "Screen pe type karta hoon." else "Type karna nahi paaya."
                saveAssistant(reply)
                reply
            }
            is Action.Remind -> {
                val id = taskDao.insert(com.samira.assistant.data.TaskEntity(text = action.text, dueEpochMillis = action.at))
                com.samira.assistant.service.ReminderScheduler(context).schedule(id, action.text, action.at)
                val reply = "Reminder set: ${action.text}"
                saveAssistant(reply)
                reply
            }
            is Action.MemorySet -> {
                memoryDao.upsert(com.samira.assistant.data.MemoryEntity(key = action.key, value = action.value))
                val reply = "Yaad rakh liya: ${action.key} = ${action.value}"
                saveAssistant(reply)
                reply
            }
            is Action.Chat -> chat(userText, recent)
        }
    }

    private suspend fun chat(userText: String, recent: List<com.samira.assistant.data.MessageEntity>): String {
        val messages = mutableListOf<ChatMessage>()
        messages += ChatMessage("system", SYSTEM_PROMPT)

        // memory summary
        val mem = memoryDao.all()
        if (mem.isNotEmpty()) {
            messages += ChatMessage("system", "User memory: " + mem.joinToString("; ") { "${it.key}=${it.value}" })
        }

        // recent conversation (oldest first)
        recent.reversed().forEach { messages += ChatMessage(it.role, it.text) }
        messages += ChatMessage("user", userText)

        // web search enrichment if the user seems to ask current/online info
        val needsSearch = SEARCH_HINT.any { userText.contains(it, ignoreCase = true) } || userText.contains("search", true)
        val hits: List<SearchHit> = if (needsSearch && settings.searchApiKey.isNotBlank()) {
            runCatching { Network.webSearch(settings, userText) }.getOrDefault(emptyList())
        } else emptyList()

        val finalMessages = if (hits.isNotEmpty()) {
            val ctx = hits.joinToString("\n") { "${it.title}: ${it.snippet} (${it.link})" }
            messages + ChatMessage("system", "Live web search results:\n$ctx")
        } else messages

        val reply = try {
            Network.llmChat(settings, finalMessages)
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
        saveAssistant(reply)
        return reply
    }

    private suspend fun saveAssistant(text: String) {
        msgDao.insert(com.samira.assistant.data.MessageEntity(role = "assistant", text = text))
    }

    // ---- action parsing (heuristic; natural phrasing) ----
    private sealed class Action {
        data class Sms(val to: String, val body: String) : Action()
        data class Call(val number: String) : Action()
        data class OpenApp(val name: String) : Action()
        data class Volume(val direction: Int, val level: Int?) : Action()
        data class Settings(val kind: String) : Action()
        data class Tap(val text: String) : Action()
        data class Type(val text: String) : Action()
        data class Remind(val text: String, val at: Long) : Action()
        data class MemorySet(val key: String, val value: String) : Action()
        data object Chat : Action()
    }

    private fun parseAction(text: String): Action {
        val t = text.trim()
        val lower = t.lowercase()

        // Explicit command syntax: "sms <to> <body>"
        val sms = Pattern.compile("(?i)^sms\\s+(\\d+)\\s+(.+)$").matcher(t)
        if (sms.find()) return Action.Sms(sms.group(1), sms.group(2))

        val call = Pattern.compile("(?i)^call\\s+(\\d+)$").matcher(t)
        if (call.find()) return Action.Call(call.group(1))

        val open = Pattern.compile("(?i)^(?:open|launch)\\s+(.+)$").matcher(t)
        if (open.find()) return Action.OpenApp(open.group(1).trim())

        val volUp = Pattern.compile("(?i)^(volume\\s+)?(up|increase)\\b").matcher(t)
        val volDown = Pattern.compile("(?i)^(volume\\s+)?(down|decrease)\\b").matcher(t)
        if (volUp.find()) return Action.Volume(+1, null)
        if (volDown.find()) return Action.Volume(-1, null)

        val settings = Pattern.compile("(?i)^settings\\s+(wifi|bluetooth|brightness|quiet|location|apps)\\b").matcher(t)
        if (settings.find()) return Action.Settings(settings.group(1))

        val tap = Pattern.compile("(?i)^tap\\s+(.+)$").matcher(t)
        if (tap.find()) return Action.Tap(tap.group(1).trim())

        val type = Pattern.compile("(?i)^type\\s+(.+)$").matcher(t)
        if (type.find()) return Action.Type(type.group(1).trim())

        val remember = Pattern.compile("(?i)^remember\\s+(.+?)\\s+(?:is|:=|as)\\s+(.+)$").matcher(t)
        if (remember.find()) return Action.MemorySet(remember.group(1).trim(), remember.group(2).trim())

        val remind = Pattern.compile("(?i)^remind(?: me)?\\s+(.+)$").matcher(t)
        if (remind.find()) {
            val at = System.currentTimeMillis() + 60_000L
            return Action.Remind(remind.group(1).trim(), at)
        }

        return Action.Chat
    }

    companion object {
        private val SEARCH_HINT = listOf(
            "search", "google", "latest", "news", "current", "today", "tonight",
            "who is", "what is", "weather", "price", "score", "headline"
        )

        private const val SYSTEM_PROMPT = """
            You are SAMIRA, an automated responsive intelligent assistant and knowledgeable companion.
            You are bilingual: respond naturally in English or Hinglish (Hindi in Latin script) matching the user's language.
            You can control the user's phone (send SMS, make calls, open apps, change volume, open settings, tap/type on screen).
            When you need current online information, the app may inject live web search results — use them if relevant.
            Be concise, friendly, and practical. Never claim to have performed an action unless the tool confirmed it.
        """.trimIndent()
    }
}
