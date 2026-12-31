package com.sia.assistant.domain.model

/** How a provider's HTTP API works. */
enum class ApiStyle { OPENAI, GEMINI, ANTHROPIC, OLLAMA }

/** Supported LLM providers. */
enum class LlmProvider(val id: String, val displayName: String) {
    OPENAI("openai", "OpenAI"),
    ANTHROPIC("anthropic", "Anthropic Claude"),
    GEMINI("gemini", "Google Gemini"),
    OPENROUTER("openrouter", "OpenRouter"),
    GROQ("groq", "Groq"),
    DEEPSEEK("deepseek", "DeepSeek"),
    GROK("grok", "Grok (xAI)"),
    MISTRAL("mistral", "Mistral AI"),
    CEREBRAS("cerebras", "Cerebras"),
    TOGETHER("together", "Together AI"),
    FIREWORKS("fireworks", "Fireworks AI"),
    PERPLEXITY("perplexity", "Perplexity"),
    SAMBANOVA("sambanova", "SambaNova"),
    NEBIUS("nebius", "Nebius AI"),
    HYPERBOLIC("hyperbolic", "Hyperbolic"),
    GITHUB("github", "GitHub Models"),
    OLLAMA("ollama", "Ollama (Local)"),
    LMSTUDIO("lmstudio", "LM Studio (Local)"),
    CUSTOM("custom", "Custom (OpenAI-compatible)");

    val apiStyle: ApiStyle
        get() = when (this) {
            GEMINI -> ApiStyle.GEMINI
            ANTHROPIC -> ApiStyle.ANTHROPIC
            OLLAMA -> ApiStyle.OLLAMA
            else -> ApiStyle.OPENAI
        }

    companion object {
        fun fromId(id: String): LlmProvider = values().firstOrNull { it.id == id } ?: OPENAI

        fun defaultBaseUrl(provider: LlmProvider): String = when (provider) {
            OPENAI -> "https://api.openai.com/v1"
            ANTHROPIC -> "https://api.anthropic.com/v1"
            GEMINI -> "https://generativelanguage.googleapis.com/v1beta"
            OPENROUTER -> "https://openrouter.ai/api/v1"
            GROQ -> "https://api.groq.com/openai/v1"
            DEEPSEEK -> "https://api.deepseek.com/v1"
            GROK -> "https://api.x.ai/v1"
            MISTRAL -> "https://api.mistral.ai/v1"
            CEREBRAS -> "https://api.cerebras.ai/v1"
            TOGETHER -> "https://api.together.xyz/v1"
            FIREWORKS -> "https://api.fireworks.ai/inference/v1"
            PERPLEXITY -> "https://api.perplexity.ai"
            SAMBANOVA -> "https://api.sambanova.ai/v1"
            NEBIUS -> "https://api.studio.nebius.ai/v1"
            HYPERBOLIC -> "https://api.hyperbolic.xyz/v1"
            GITHUB -> "https://models.github.ai/inference"
            OLLAMA -> "http://localhost:11434"
            LMSTUDIO -> "http://localhost:1234/v1"
            CUSTOM -> ""
        }

        fun defaultModel(provider: LlmProvider): String = when (provider) {
            OPENAI -> "gpt-4o-mini"
            ANTHROPIC -> "claude-sonnet-4-5"
            GEMINI -> "gemini-2.5-flash"
            OPENROUTER -> "openrouter/auto"
            GROQ -> "llama-3.3-70b-versatile"
            DEEPSEEK -> "deepseek-chat"
            GROK -> "grok-3-mini"
            MISTRAL -> "mistral-small-latest"
            CEREBRAS -> "llama-3.3-70b"
            TOGETHER -> "meta-llama/Llama-3.3-70B-Instruct-Turbo"
            FIREWORKS -> "accounts/fireworks/models/llama-v3p3-70b-instruct"
            PERPLEXITY -> "sonar"
            SAMBANOVA -> "Meta-Llama-3.3-70B-Instruct"
            NEBIUS -> "meta-llama/Llama-3.3-70B-Instruct"
            HYPERBOLIC -> "meta-llama/Llama-3.3-70B-Instruct"
            GITHUB -> "openai/gpt-4o-mini"
            OLLAMA -> "llama3.2"
            LMSTUDIO -> "local-model"
            CUSTOM -> ""
        }

        fun chatEndpoint(provider: LlmProvider): String = when (provider) {
            GEMINI -> "/models/%s:generateContent"
            OLLAMA -> "/api/chat"
            ANTHROPIC -> "/messages"
            else -> "/chat/completions"
        }

        fun authHeader(provider: LlmProvider): String = when (provider) {
            GEMINI -> "X-Goog-Api-Key"
            ANTHROPIC -> "x-api-key"
            else -> "Authorization"
        }

        fun usesBearer(provider: LlmProvider): Boolean =
            provider != GEMINI && provider != ANTHROPIC

        /** Local providers work without an API key. */
        fun needsApiKey(provider: LlmProvider): Boolean =
            provider != OLLAMA && provider != LMSTUDIO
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
    fun defaultBaseUrl(): String = LlmProvider.defaultBaseUrl(provider)

    /** Default model for each provider. */
    fun defaultModel(): String = LlmProvider.defaultModel(provider)

    /** Auth header name for each provider. */
    fun authHeader(): String = LlmProvider.authHeader(provider)

    /** Whether this provider uses Bearer token format. */
    fun usesBearer(): Boolean = LlmProvider.usesBearer(provider)

    /** Chat endpoint path for each provider. */
    fun chatEndpoint(): String = LlmProvider.chatEndpoint(provider)
}
