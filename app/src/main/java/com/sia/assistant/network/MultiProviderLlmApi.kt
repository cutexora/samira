package com.sia.assistant.network

import android.content.Context
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.sia.assistant.domain.model.ApiStyle
import com.sia.assistant.domain.model.LlmProvider
import com.sia.assistant.domain.model.LlmProviderConfig
import com.sia.assistant.domain.usecase.LlmGateway
import com.sia.assistant.domain.usecase.LlmMessage
import com.sia.assistant.domain.usecase.LlmResponse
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
            if (!config.isEnabled || (LlmProvider.needsApiKey(config.provider) && config.apiKey.isBlank())) {
                return LlmResponse("", "API key not configured. Open Settings, pick a provider, paste your API key and fetch models.")
            }

            val client = OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(180, TimeUnit.SECONDS)
                .build()

            when (config.provider.apiStyle) {
                ApiStyle.GEMINI -> callGoogleGemini(client, config, messages)
                ApiStyle.ANTHROPIC -> callAnthropic(client, config, messages)
                ApiStyle.OLLAMA -> callOllama(client, config, messages)
                ApiStyle.OPENAI -> callOpenAiCompatible(client, config, messages)
            }
        } catch (e: Exception) {
            LlmResponse("", e.message ?: "Unknown LLM error")
        }
    }

    /** Reads from the same SharedPreferences ("sia_app") that Settings writes to. */
    private fun loadConfig(): LlmProviderConfig {
        val prefs = context.getSharedPreferences("sia_app", Context.MODE_PRIVATE)
        val providerId = prefs.getString("llm_provider", "openai") ?: "openai"
        val provider = LlmProvider.fromId(providerId)
        val baseUrl = prefs.getString("llm_base_url", "")?.takeIf { it.isNotBlank() }
            ?: LlmProvider.defaultBaseUrl(provider)
        val model = prefs.getString("llm_model", "")?.takeIf { it.isNotBlank() }
            ?: LlmProvider.defaultModel(provider)
        return LlmProviderConfig(
            provider = provider,
            apiKey = prefs.getString("llm_api_key", "") ?: "",
            baseUrl = baseUrl,
            model = model
        )
    }

    /** OpenAI-compatible providers: /chat/completions with Bearer auth. */
    private suspend fun callOpenAiCompatible(
        client: OkHttpClient,
        config: LlmProviderConfig,
        messages: List<LlmMessage>
    ): LlmResponse {
        val baseUrl = config.baseUrl.trimEnd('/')
        val url = "$baseUrl/chat/completions"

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
        val builder = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .post(body)
        if (config.apiKey.isNotBlank()) builder.header("Authorization", "Bearer ${config.apiKey}")
        if (config.provider == LlmProvider.OPENROUTER) {
            builder.header("HTTP-Referer", "https://sia.assistant")
            builder.header("X-Title", "Sia Assistant")
        }

        client.newCall(builder.build()).execute().use { response ->
            val text = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                return LlmResponse("", "LLM HTTP ${response.code}: $text")
            }
            return parseOpenAiResponse(text)
        }
    }

    /** Google Gemini native endpoint - generateContent with X-Goog-Api-Key. */
    private suspend fun callGoogleGemini(
        client: OkHttpClient,
        config: LlmProviderConfig,
        messages: List<LlmMessage>
    ): LlmResponse {
        val baseUrl = config.baseUrl.trimEnd('/')
        val model = config.model.removePrefix("models/")
        val url = "$baseUrl/models/$model:generateContent"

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
        root.add("contents", contents)

        val systemText = messages.filter { it.role == "system" }.joinToString("\n") { it.content }
        if (systemText.isNotBlank()) {
            val sysObj = JsonObject()
            val sysParts = JsonArray()
            val sysPart = JsonObject()
            sysPart.addProperty("text", systemText)
            sysParts.add(sysPart)
            sysObj.add("parts", sysParts)
            root.add("systemInstruction", sysObj)
        }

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

    /** Anthropic Claude native Messages API. */
    private suspend fun callAnthropic(
        client: OkHttpClient,
        config: LlmProviderConfig,
        messages: List<LlmMessage>
    ): LlmResponse {
        val baseUrl = config.baseUrl.trimEnd('/')
        val url = "$baseUrl/messages"

        val systemText = messages.filter { it.role == "system" }.joinToString("\n") { it.content }
        val msgArray = JsonArray()
        for (msg in messages) {
            if (msg.role == "system") continue
            val obj = JsonObject()
            obj.addProperty("role", if (msg.role == "assistant") "assistant" else "user")
            obj.addProperty("content", msg.content)
            msgArray.add(obj)
        }
        val root = JsonObject()
        root.addProperty("model", config.model)
        root.addProperty("max_tokens", 2048)
        if (systemText.isNotBlank()) root.addProperty("system", systemText)
        root.add("messages", msgArray)

        val body = gson.toJson(root).toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url(url)
            .header("x-api-key", config.apiKey)
            .header("anthropic-version", "2023-06-01")
            .header("Content-Type", "application/json")
            .post(body)
            .build()

        client.newCall(request).execute().use { response ->
            val text = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                return LlmResponse("", "Anthropic HTTP ${response.code}: $text")
            }
            return parseAnthropicResponse(text)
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
            if (json.has("error")) {
                val errObj = json.get("error")
                val msg = if (errObj.isJsonObject) errObj.asJsonObject.get("message")?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive?.asString else errObj.toString()
                return LlmResponse("", msg ?: "LLM error")
            }
            val choices = json.getAsJsonArray("choices")
            if (choices == null || choices.isEmpty) {
                return LlmResponse("", "No response from LLM")
            }
            val message = choices[0].asJsonObject.getAsJsonObject("message")
            val content = message?.get("content")
            if (content == null || content.isJsonNull) return LlmResponse("", "Empty response from LLM")
            if (content.isJsonArray) {
                // Some providers return content blocks: [{"type":"text","text":"..."}]
                val sb = StringBuilder()
                for (el in content.asJsonArray) {
                    if (el.isJsonObject) {
                        val t = el.asJsonObject.get("text")
                        if (t != null && t.isJsonPrimitive) sb.append(t.asJsonPrimitive.asString)
                    }
                }
                return LlmResponse(sb.toString())
            }
            LlmResponse(content.asJsonPrimitive.asString)
        }.getOrDefault(LlmResponse("", "Failed to parse LLM response"))
    }

    private fun parseGeminiResponse(text: String): LlmResponse {
        return runCatching {
            val json = JsonParser.parseString(text).asJsonObject
            if (json.has("error")) {
                val errMsg = json.getAsJsonObject("error")?.get("message")?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive?.asString
                return LlmResponse("", errMsg ?: "Gemini error")
            }
            val candidates = json.getAsJsonArray("candidates")
            if (candidates == null || candidates.isEmpty) {
                return LlmResponse("", "No response from Gemini")
            }
            val parts = candidates[0].asJsonObject
                .getAsJsonObject("content")
                ?.getAsJsonArray("parts")
            if (parts == null || parts.isEmpty) return LlmResponse("", "Empty response from Gemini")
            val sb = StringBuilder()
            for (p in parts) {
                val o = p.asJsonObject
                val t = o.get("text")
                if (t == null || !t.isJsonPrimitive) continue
                val thought = o.get("thought")
                if (thought != null && thought.isJsonPrimitive) {
                    val isThought = try { thought.asJsonPrimitive.asBoolean } catch (e: Exception) { false }
                    if (isThought) continue
                }
                sb.append(t.asJsonPrimitive.asString)
            }
            LlmResponse(sb.toString())
        }.getOrDefault(LlmResponse("", "Failed to parse Gemini response"))
    }

    private fun parseAnthropicResponse(text: String): LlmResponse {
        return runCatching {
            val json = JsonParser.parseString(text).asJsonObject
            if (json.has("error")) {
                val errObj = json.get("error")
                val msg = if (errObj.isJsonObject) errObj.asJsonObject.get("message")?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive?.asString else errObj.toString()
                return LlmResponse("", msg ?: "Anthropic error")
            }
            val content = json.getAsJsonArray("content")
                ?: return LlmResponse("", "Empty response from Anthropic")
            val sb = StringBuilder()
            for (el in content) {
                if (!el.isJsonObject) continue
                val o = el.asJsonObject
                val type = o.get("type")?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive?.asString
                if (type == "text") {
                    o.get("text")?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive?.asString?.let { sb.append(it) }
                }
            }
            LlmResponse(sb.toString())
        }.getOrDefault(LlmResponse("", "Failed to parse Anthropic response"))
    }

    private fun parseOllamaResponse(text: String): LlmResponse {
        return runCatching {
            val json = JsonParser.parseString(text).asJsonObject
            val message = json.getAsJsonObject("message")
            val content = message?.get("content")?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive?.asString
            LlmResponse(content ?: "")
        }.getOrDefault(LlmResponse("", "Failed to parse Ollama response"))
    }
}
