package com.sia.assistant.domain.usecase

import com.sia.assistant.domain.model.SearchResult

/** Orchestrates a chat turn: optional web search enrichment then LLM response. */
class ChatOrchestratorUseCase(
    private val llmGateway: LlmGateway,
    private val searchGateway: SearchGateway?,
    private val systemPrompt: String
) {

    suspend fun invoke(userText: String, history: List<LlmMessage>): String {
        val messages = mutableListOf<LlmMessage>()
        messages += LlmMessage("system", systemPrompt)

        // Add recent history (last 10)
        val recent = history.takeLast(10)
        messages += recent

        // Decide if web search is needed
        val needsSearch = shouldSearch(userText)
        var searchContext = ""
        if (needsSearch && searchGateway != null) {
            val searchResult = try {
                searchGateway.search(userText)
            } catch (e: Exception) {
                SearchResponse(emptyList(), e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName)
            }
            if (searchResult.error == null && searchResult.results.isNotEmpty()) {
                searchContext = searchResult.results.joinToString("\n") {
                    "${it.title}: ${it.snippet} (${it.link})"
                }
            }
        }

        val finalUserText = if (searchContext.isNotEmpty()) {
            "$userText\n\nLive web search results:\n$searchContext"
        } else userText

        messages += LlmMessage("user", finalUserText)

        return try {
            val response = llmGateway.chat(messages)
            if (response.error != null) "Error: ${response.error}" else response.text
        } catch (e: Exception) {
            "Error: ${e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName}"
        }
    }

    private fun shouldSearch(text: String): Boolean {
        val lower = text.lowercase()
        return listOf(
            "search", "google", "latest", "news", "current", "today", "tonight",
            "who is", "what is", "weather", "price", "score", "headline", "kya",
            "kab", "kahan", "kaise", "kitna", "kaun", "kyun"
        ).any { lower.contains(it) }
    }
}
