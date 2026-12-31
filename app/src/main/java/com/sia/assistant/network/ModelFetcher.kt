package com.sia.assistant.network

import com.google.gson.JsonElement
import com.google.gson.JsonParser
import com.sia.assistant.domain.model.ApiStyle
import com.sia.assistant.domain.model.LlmProvider
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Fetches the full model list of a provider (free + paid) so the user can pick any model.
 * - OpenAI-compatible providers: GET {baseUrl}/models
 * - GitHub Models: GET https://models.github.ai/catalog/models
 * - Gemini: GET {baseUrl}/models?key=...
 * - Anthropic: GET {baseUrl}/models (x-api-key + anthropic-version)
 * - Ollama: GET {baseUrl}/api/tags
 */
class ModelFetcher {

    data class FetchResult(val models: List<String>, val error: String? = null)

    fun fetch(provider: LlmProvider, apiKey: String, baseUrl: String): FetchResult {
        val client = OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
        return try {
            val base = baseUrl.trim().trimEnd('/').ifEmpty { LlmProvider.defaultBaseUrl(provider) }
            when (provider.apiStyle) {
                ApiStyle.GEMINI -> fetchGemini(client, apiKey, base)
                ApiStyle.ANTHROPIC -> fetchAnthropic(client, apiKey, base)
                ApiStyle.OLLAMA -> fetchOllama(client, base)
                ApiStyle.OPENAI ->
                    if (provider == LlmProvider.GITHUB) fetchGitHub(client, apiKey)
                    else fetchOpenAiCompatible(client, apiKey, base)
            }
        } catch (e: Exception) {
            FetchResult(emptyList(), e.message ?: "Failed to fetch models")
        }
    }

    private fun fetchOpenAiCompatible(client: OkHttpClient, apiKey: String, base: String): FetchResult {
        val builder = Request.Builder()
            .url("$base/models")
            .header("Accept", "application/json")
        if (apiKey.isNotBlank()) builder.header("Authorization", "Bearer $apiKey")
        if (base.contains("openrouter.ai")) {
            builder.header("HTTP-Referer", "https://sia.assistant")
            builder.header("X-Title", "Sia Assistant")
        }
        return executeAndParse(client, builder.build())
    }

    private fun fetchGitHub(client: OkHttpClient, apiKey: String): FetchResult {
        val builder = Request.Builder()
            .url("https://models.github.ai/catalog/models")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
        if (apiKey.isNotBlank()) builder.header("Authorization", "Bearer $apiKey")
        return executeAndParse(client, builder.build())
    }

    private fun fetchAnthropic(client: OkHttpClient, apiKey: String, base: String): FetchResult {
        val ids = LinkedHashSet<String>()
        var afterId: String? = null
        for (page in 0 until 10) {
            val url = StringBuilder("$base/models?limit=1000")
            if (afterId != null) url.append("&after_id=").append(afterId)
            val request = Request.Builder()
                .url(url.toString())
                .header("x-api-key", apiKey)
                .header("anthropic-version", "2023-06-01")
                .header("Accept", "application/json")
                .build()
            val res = execute(client, request)
            if (res.error != null) return FetchResult(emptyList(), res.error)
            val root = res.json ?: return FetchResult(emptyList(), "Invalid JSON from Anthropic")
            extractIds(root, ids)
            val obj = if (root.isJsonObject) root.asJsonObject else null
            val hasMore = obj?.get("has_more")?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive?.asBoolean ?: false
            val lastId = obj?.get("last_id")?.takeIf { it.isJsonPrimitive && !it.asJsonPrimitive.isJsonNull }?.asJsonPrimitive?.asString
            if (!hasMore || lastId.isNullOrBlank() || lastId == afterId) break
            afterId = lastId
        }
        return FetchResult(ids.sorted(), null)
    }

    private fun fetchGemini(client: OkHttpClient, apiKey: String, base: String): FetchResult {
        val ids = LinkedHashSet<String>()
        var pageToken: String? = null
        for (page in 0 until 10) {
            val url = StringBuilder("$base/models?key=$apiKey&pageSize=1000")
            if (pageToken != null) url.append("&pageToken=").append(pageToken)
            val request = Request.Builder()
                .url(url.toString())
                .header("Accept", "application/json")
                .build()
            val res = execute(client, request)
            if (res.error != null) return FetchResult(emptyList(), res.error)
            val root = res.json ?: return FetchResult(emptyList(), "Invalid JSON from Gemini")
            extractIds(root, ids)
            val obj = if (root.isJsonObject) root.asJsonObject else null
            pageToken = obj?.get("nextPageToken")?.takeIf { it.isJsonPrimitive && !it.asJsonPrimitive.isJsonNull }?.asJsonPrimitive?.asString
            if (pageToken.isNullOrBlank()) break
        }
        return FetchResult(ids.sorted(), null)
    }

    private fun fetchOllama(client: OkHttpClient, base: String): FetchResult {
        val request = Request.Builder()
            .url("$base/api/tags")
            .header("Accept", "application/json")
            .build()
        return executeAndParse(client, request)
    }

    private fun executeAndParse(client: OkHttpClient, request: Request): FetchResult {
        val res = execute(client, request)
        if (res.error != null) return FetchResult(emptyList(), res.error)
        val root = res.json ?: return FetchResult(emptyList(), "Invalid JSON response")
        val ids = LinkedHashSet<String>()
        extractIds(root, ids)
        if (ids.isEmpty()) return FetchResult(emptyList(), "No models found for this key/endpoint")
        return FetchResult(ids.sorted(), null)
    }

    private data class RawResponse(val json: JsonElement? = null, val error: String? = null)

    private fun execute(client: OkHttpClient, request: Request): RawResponse {
        return try {
            client.newCall(request).execute().use { response ->
                val text = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    val snippet = text.replace("\n", " ").take(280)
                    val hint = when (response.code) {
                        401, 403 -> "Invalid API key or not allowed"
                        404 -> "Endpoint not found — check Base URL"
                        429 -> "Rate limited — try again in a bit"
                        else -> "HTTP ${response.code}"
                    }
                    return RawResponse(null, "$hint: $snippet")
                }
                RawResponse(JsonParser.parseString(text))
            }
        } catch (e: Exception) {
            RawResponse(null, e.message ?: "Network error")
        }
    }

    /** Extracts model ids from OpenAI (`data[]`), Gemini (`models[]`), GitHub (array) and Ollama (`models[]`) shapes. */
    private fun extractIds(root: JsonElement, out: MutableSet<String>) {
        when {
            root.isJsonArray -> {
                for (el in root.asJsonArray) addModel(out, el)
            }
            root.isJsonObject -> {
                val obj = root.asJsonObject
                val data = obj.get("data")
                if (data != null && data.isJsonArray) {
                    for (el in data.asJsonArray) addModel(out, el)
                }
                val models = obj.get("models")
                if (models != null && models.isJsonArray) {
                    for (el in models.asJsonArray) addModel(out, el)
                }
            }
        }
    }

    private fun addModel(out: MutableSet<String>, el: JsonElement) {
        if (el == null || el.isJsonNull) return
        if (el.isJsonPrimitive) {
            val s = el.asJsonPrimitive.asString.trim()
            if (s.isNotEmpty()) out.add(s.removePrefix("models/"))
            return
        }
        if (!el.isJsonObject) return
        val o = el.asJsonObject
        val keys = listOf("id", "name", "model", "model_id")
        for (k in keys) {
            val v = o.get(k)
            if (v != null && v.isJsonPrimitive && v.asJsonPrimitive.isString) {
                val s = v.asJsonPrimitive.asString.trim()
                if (s.isNotEmpty()) {
                    out.add(s.removePrefix("models/"))
                    return
                }
            }
        }
    }
}
