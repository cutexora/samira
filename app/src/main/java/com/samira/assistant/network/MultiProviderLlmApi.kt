package com.samira.assistant.network

import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.samira.assistant.data.repository.AppRepository
import com.samira.assistant.domain.model.LlmProvider
import com.samira.assistant.domain.model.LlmProviderConfig
import com.samira.assistant.domain.usecase.LlmGateway
import com.samira.assistant.domain.usecase.LlmMessage
import com.samira.assistant.domain.usecase.LlmResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class MultiProviderLlmApi(private val context: Context) : LlmGateway {

    private val gson = Gson()
    private val repository by lazy { AppRepository.getInstance(context) }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    override suspend fun chat(messages: List<LlmMessage>): LlmResponse = withContext(Dispatchers.IO) {
        try {
            val config = loadConfig()
            if (!config.isEnabled || (config.apiKey.isBlank() && config.provider != LlmProvider.OLLAMA)) {
                return@withContext LlmResponse(
                    "",
                    "LLM API key not configured. Open Settings to add your ${config.provider.displayName} key."
                )
            }

            when (config.provider) {
                LlmProvider.GEMINI, LlmProvider.GOOGLE -> callGoogleGemini(config, messages)
                LlmProvider.OLLAMA -> callOllama(config, messages)
                else -> callOpenAiCompatible(config, messages)
            }
        } catch (e: Exception) {
            LlmResponse("", e.message ?: "Unknown LLM error")
        }
    }

    private fun loadConfig(): LlmProviderConfig {
        val map = repository.getProviderConfig()
        val provider = LlmProvider.fromId(map["provider"] ?: LlmProvider.OPENAI.id)
        val baseUrl = (map["baseUrl"] ?: "").ifBlank { LlmProvider.defaultBaseUrl(provider) }
        val model = (map["model"] ?: "").ifBlank { LlmProvider.defaultModel(provider) }
        return LlmProviderConfig(
            provider = provider,
            apiKey = map["apiKey"] ?: "",
            baseUrl = baseUrl,
            model = model
        )
    }

    /** OpenAI, OpenRouter, DeepSeek, Grok, Custom - all use /chat/completions with Bearer auth. */
    private fun callOpenAiCompatible(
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

        httpClient.newCall(request).execute().use { response ->
            val text = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                return LlmResponse("", "LLM HTTP ${response.code}: ${extractErrorMessage(text)}")
            }
            return parseOpenAiResponse(text)
        }
    }

    /** Google Gemini / Google AI - uses generateContent endpoint with X-Goog-Api-Key header. */
    private fun callGoogleGemini(
        config: LlmProviderConfig,
        messages: List<LlmMessage>
    ): LlmResponse {
        val baseUrl = config.baseUrl.trimEnd('/')
        val model = config.model
        val url = "$baseUrl/models/$model:generateContent"

        val systemMsg = messages.firstOrNull { it.role == "system" }?.content
        val contents = JsonArray()
        for (msg in messages) {
            if (msg.role == "system") continue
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
        if (!systemMsg.isNullOrBlank()) {
            val sysObj = JsonObject()
            val sysParts = JsonArray()
            val sysPart = JsonObject()
            sysPart.addProperty("text", systemMsg)
            sysParts.add(sysPart)
            sysObj.add("parts", sysParts)
            root.add("system_instruction", sysObj)
        }
        root.add("contents", contents)

        val body = gson.toJson(root).toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url(url)
            .header("X-Goog-Api-Key", config.apiKey)
            .header("Content-Type", "application/json")
            .post(body)
            .build()

        httpClient.newCall(request).execute().use { response ->
            val text = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                return LlmResponse("", "Gemini HTTP ${response.code}: ${extractErrorMessage(text)}")
            }
            return parseGeminiResponse(text)
        }
    }

    /** Ollama - local, /api/chat, no auth typically. */
    private fun callOllama(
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

        httpClient.newCall(request).execute().use { response ->
            val text = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                return LlmResponse("", "Ollama HTTP ${response.code}: ${extractErrorMessage(text)}")
            }
            return parseOllamaResponse(text)
        }
    }

    private fun extractErrorMessage(raw: String): String {
        return runCatching {
            val json = JsonParser.parseString(raw).asJsonObject
            val errObj = json.get("error")
            when {
                errObj == null -> raw.take(180)
                errObj.isJsonObject -> errObj.asJsonObject.get("message")?.asString ?: raw.take(180)
                else -> errObj.asString
            }
        }.getOrElse { raw.take(180) }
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
