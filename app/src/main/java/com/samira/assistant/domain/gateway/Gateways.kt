package com.samira.assistant.domain.usecase

/** Result of LLM generation. */
data class LlmResponse(val text: String, val error: String? = null)

/** Result of web search. */
data class SearchResponse(val results: List<com.samira.assistant.domain.model.SearchResult>, val error: String? = null)

/** Port for LLM chat completions. */
interface LlmGateway {
    suspend fun chat(messages: List<LlmMessage>): LlmResponse
}

data class LlmMessage(val role: String, val content: String)

/** Port for web search. */
interface SearchGateway {
    suspend fun search(query: String): SearchResponse
}

/** Port for phone actions. */
interface PhoneGateway {
    suspend fun sendSms(to: String, body: String): Boolean
    suspend fun call(number: String): Boolean
    suspend fun openApp(query: String): Boolean
    suspend fun volume(direction: Int, level: Int?): Boolean
    suspend fun openSettings(kind: String): Boolean
    suspend fun tapText(text: String): Boolean
    suspend fun typeText(text: String): Boolean
}

/** Port for text-to-speech. */
interface SpeechGateway {
    fun speak(text: String)
    fun stop()
    fun isSpeaking(): Boolean
}

/** Port for speech-to-text. */
interface ListeningGateway {
    fun startListening(callback: (String) -> Unit)
    fun stopListening()
    fun isListening(): Boolean
}
