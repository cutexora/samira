package com.samira.assistant.domain.model

/** Supported LLM providers. */
enum class LlmProvider(val id: String, override val displayName: String) {
    OPENAI("openai", "OpenAI"),
    GEMINI("gemini", "Google Gemini"),
    OPENROUTER("openrouter", "OpenRouter"),
    OLLAMA("ollama", "Ollama (Local)"),
    DEEPSEEK("deepseek", "DeepSeek"),
    GOOGLE("google", "Google AI"),
    GROK("grok", "Grok (xAI)"),
    CUSTOM("custom", "Custom Provider");

    companion object {
        fun fromId(id: String): LlmProvider = values().firstOrNull { it.id == id } ?: OPENAI

        fun defaultBaseUrl(provider: LlmProvider): String = when (provider) {
            LlmProvider.OPENAI -> "https://api.openai.com/v1"
            LlmProvider.GEMINI -> "https://generativelanguage.googleapis.com/v1beta"
            LlmProvider.OPENROUTER -> "https://openrouter.ai/api/v1"
            LlmProvider.OLLAMA -> "http://localhost:11434"
            LlmProvider.DEEPSEEK -> "https://api.deepseek.com/v1"
            LlmProvider.GOOGLE -> "https://generativelanguage.googleapis.com/v1"
            LlmProvider.GROK -> "https://api.x.ai/v1"
            LlmProvider.CUSTOM -> ""
        }

        fun defaultModel(provider: LlmProvider): String = when (provider) {
            LlmProvider.OPENAI -> "gpt-4o-mini"
            LlmProvider.GEMINI -> "gemini-1.5-flash"
            LlmProvider.OPENROUTER -> "openrouter/auto"
            LlmProvider.OLLAMA -> "llama3.2"
            LlmProvider.DEEPSEEK -> "deepseek-chat"
            LlmProvider.GOOGLE -> "gemini-1.5-flash"
            LlmProvider.GROK -> "grok-beta"
            LlmProvider.CUSTOM -> ""
        }

        fun chatEndpoint(provider: LlmProvider): String = when (provider) {
            LlmProvider.GEMINI -> "/models/%s:generateContent"
            LlmProvider.OLLAMA -> "/api/chat"
            else -> "/chat/completions"
        }

        fun authHeader(provider: LlmProvider): String = when (provider) {
            LlmProvider.GEMINI, LlmProvider.GOOGLE -> "X-Goog-Api-Key"
            else -> "Authorization"
        }

        fun usesBearer(provider: LlmProvider): Boolean = provider != LlmProvider.GEMINI && provider != LlmProvider.GOOGLE
    }
}

/** Complete LLM provider configuration. */
data class LlmProviderConfig(
    val provider: LlmProvider = LlmProvider.OPENAI,
    val apiKey: String = "",
    val baseUrl: String = "",
    val model: String = "",
    val isEnabled: Boolean = true
) {
    /** Default base URL for each provider. */
    fun defaultBaseUrl(): String = when (provider) {
        LlmProvider.OPENAI -> "https://api.openai.com/v1"
        LlmProvider.GEMINI -> "https://generativelanguage.googleapis.com/v1beta"
        LlmProvider.OPENROUTER -> "https://openrouter.ai/api/v1"
        LlmProvider.OLLAMA -> "http://localhost:11434"
        LlmProvider.DEEPSEEK -> "https://api.deepseek.com/v1"
        LlmProvider.GOOGLE -> "https://generativelanguage.googleapis.com/v1"
        LlmProvider.GROK -> "https://api.x.ai/v1"
        LlmProvider.CUSTOM -> ""
    }

    /** Default model for each provider. */
    fun defaultModel(): String = when (provider) {
        LlmProvider.OPENAI -> "gpt-4o-mini"
        LlmProvider.GEMINI -> "gemini-1.5-flash"
        LlmProvider.OPENROUTER -> "openrouter/auto"
        LlmProvider.OLLAMA -> "llama3.2"
        LlmProvider.DEEPSEEK -> "deepseek-chat"
        LlmProvider.GOOGLE -> "gemini-1.5-flash"
        LlmProvider.GROK -> "grok-beta"
        LlmProvider.CUSTOM -> ""
    }

    /** Auth header name for each provider. */
    fun authHeader(): String = when (provider) {
        LlmProvider.GEMINI, LlmProvider.GOOGLE -> "X-Goog-Api-Key"
        else -> "Authorization"
    }

    /** Whether this provider uses Bearer token format. */
    fun usesBearer(): Boolean = provider != LlmProvider.GEMINI && provider != LlmProvider.GOOGLE

    /** Chat endpoint path for each provider. */
    fun chatEndpoint(): String = when (provider) {
        LlmProvider.GEMINI -> "/models/%s:generateContent"
        LlmProvider.OLLAMA -> "/api/chat"
        else -> "/chat/completions"
    }
}
