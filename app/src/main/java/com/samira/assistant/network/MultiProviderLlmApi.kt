package com.samira.assistant.network

import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.samira.assistant.domain.usecase.LlmGateway
import com.samira.assistant.domain.usecase.LlmMessage
import com.samira.assistant.domain.usecase.LlmResponse
import com.samira.assistant.domain.model.LlmProvider
import com.samira.assistant.domain.model.LlmProviderConfig
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class MultiProviderLlmApi(private val context: Context) : LlmGateway {

    private val gson = Gson()

    override suspend fun chat(messages: List<LlmMessage>): LlmResponse {
        return try {
            val config = loadConfig()
            if (!config.isEnabled || config.apiKey.isBlank() && config.provider != LlmProvider.OLLAMA) {
                return LlmResponse("", "LLM API key not configured. Please set it in Settings.")
            }

            val client = OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(120, TimeUnit.SECONDS)
                .build()

            when (config.provider) {
                LlmProvider.GEMINI, LlmProvider.GOOGLE -> callGoogleGemini(client, config, messages)
                LlmProvider.OLLAMA -> callOllama(client, config, messages)
                else -> callOpenAiCompatible(client, config, messages)
            }
        } catch (e: Exception) {
            LlmResponse("", e.message ?: "Unknown LLM error")
        }
    }

    private suspend fun loadConfig(): LlmProviderConfig {
        val prefs = context.getSharedPreferences("samira_settings", Context.MODE_PRIVATE)
        val providerId = prefs.getString("llm_provider", "openai") ?: "openai"
        val provider = LlmProvider.fromId(providerId)
        return LlmProviderConfig(
            provider = provider,
            apiKey = prefs.getString("llm_api_key", "") ?: "",
            baseUrl = prefs.getString("llm_base_url", "") ?: LlmProvider.defaultBaseUrl(provider),
            model = prefs.getString("llm_model", "") ?: LlmProvider.defaultModel(provider)
        )
    }

    /** OpenAI, OpenRouter, DeepSeek, Grok, Custom - all use /chat/completions with Bearer auth. */
    private suspend fun callOpenAiCompatible(
        client: OkHttpClient,
        config: LlmProviderConfig,
        messages: List<LlmMessage>
    ): LlmResponse {
        val baseUrl = config.baseUrl.trimEnd('/')
        val url = "$baseUrl${LlmProvider.chatEndpoint(config.provider).format(config.model)}"

        val jsonArray = JsonArray()
        for (msg in messages) {
            val obj = JsonObject()
            obj.addProperty("role", msg.role)
            obj.addProperty("content", msg.content)
            jsonArray.add(obj)
        }
        val root = JsonObject()
        root.addProperty("model", config.model)
        root.add("messages", jsonArray)
        root.addProperty("temperature", 0.7)
        root.addProperty("max_tokens", 2000)
        root.addProperty("stream", false)

        val body = gson.toJson(root).toRequestBody("application/json".toMediaType())
        val authHeader = if (LlmProvider.usesBearer(config.provider)) "Bearer ${config.apiKey}" else config.apiKey

        val request = Request.Builder()
            .url(url)
            .header(LlmProvider.authHeader(config.provider), authHeader)
            .header("Content-Type", "application/json")
            .post(body)
            .build()

        client.newCall(request).execute().use { response ->
            val text = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                return LlmResponse("", "LLM HTTP ${response.code}: $text")
            }
            return parseOpenAiResponse(text)
        }
    }

    /** Google Gemini / Google AI - uses generateContent endpoint with X-Goog-Api-Key header. */
    private suspend fun callGoogleGemini(
        client: OkHttpClient,
        config: LlmProviderConfig,
        messages: List<LlmMessage>
    ): LlmResponse {
        val baseUrl = config.baseUrl.trimEnd('/')
        val model = config.model
        val url = "$baseUrl/models/$model:generateContent?key=${config.apiKey}"

        // Convert messages to Gemini format
        val contents = JsonArray()
        for (msg in messages) {
            val obj = JsonObject()
            obj.addProperty("role", if (msg.role == "assistant") "model" else "user")
            val parts = JsonArray()
            val part = JsonObject()
            part.addProperty("text", msg.content)
            parts.add(part)
            obj.add("parts", parts)
            contents.add(obj)
        }
        val root = JsonObject()
        root.add("contents", contents)

        val body = gson.toJson(root).toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url(url)
            .header("X-Goog-Api-Key", config.apiKey)
            .header("Content-Type", "application/json")
            .post(body)
            .build()

        client.newCall(request).execute().use { response ->
            val text = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                return LlmResponse("", "Gemini HTTP ${response.code}: $text")
            }
            return parseGeminiResponse(text)
        }
    }

    /** Ollama - local, /api/chat, no auth typically. */
    private suspend fun callOllama(
        client: OkHttpClient,
        config: LlmProviderConfig,
        messages: List<LlmMessage>
    ): LlmResponse {
        val baseUrl = config.baseUrl.trimEnd('/')
        val url = "$baseUrl/api/chat"

        val msgArray = JsonArray()
        for (msg in messages) {
            val obj = JsonObject()
            obj.addProperty("role", msg.role)
            obj.addProperty("content", msg.content)
            msgArray.add(obj)
        }
        val root = JsonObject()
        root.addProperty("model", config.model)
        root.add("messages", msgArray)
        root.addProperty("stream", false)

        val body = gson.toJson(root).toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .post(body)
            .build()

        client.newCall(request).execute().use { response ->
            val text = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                return LlmResponse("", "Ollama HTTP ${response.code}: $text")
            }
            return parseOllamaResponse(text)
        }
    }

    private fun parseOpenAiResponse(text: String): LlmResponse {
        return runCatching {
            val json = JsonParser.parseString(text).asJsonObject
            val choices = json.getAsJsonArray("choices")
            if (choices == null || choices.isEmpty) {
                return LlmResponse("", "No response from LLM")
            }
            val message = choices[0].asJsonObject.getAsJsonObject("message")
            val content = message.get("content")?.asString
            LlmResponse(content ?: "")
        }.getOrDefault(LlmResponse("", "Failed to parse LLM response"))
    }

    private fun parseGeminiResponse(text: String): LlmResponse {
        return runCatching {
            val json = JsonParser.parseString(text).asJsonObject
            val candidates = json.getAsJsonArray("candidates")
            if (candidates == null || candidates.isEmpty) {
                return LlmResponse("", "No response from Gemini")
            }
            val content = candidates[0].asJsonObject
                .getAsJsonObject("content")
                .getAsJsonArray("parts")
                .get(0).asJsonObject
                .get("text")?.asString
            LlmResponse(content ?: "")
        }.getOrDefault(LlmResponse("", "Failed to parse Gemini response"))
    }

    private fun parseOllamaResponse(text: String): LlmResponse {
        return runCatching {
            val json = JsonParser.parseString(text).asJsonObject
            val message = json.getAsJsonObject("message")
            val content = message?.get("content")?.asString
            LlmResponse(content ?: "")
        }.getOrDefault(LlmResponse("", "Failed to parse Ollama response"))
    }
}
