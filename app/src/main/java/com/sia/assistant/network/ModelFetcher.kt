package com.sia.assistant.network

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.sia.assistant.domain.model.ApiStyle
import com.sia.assistant.domain.model.LlmProvider
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Fetches the currently working chat models of a provider (free + paid),
 * filters out non-chat / obsolete models, and marks which ones are free.
 */
class ModelFetcher {

    data class ModelOption(val id: String, val isFree: Boolean)

    data class FetchResult(val models: List<ModelOption>, val error: String? = null)

    fun fetch(provider: LlmProvider, apiKey: String, baseUrl: String): FetchResult {
        val client = OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
        return try {
            val base = baseUrl.trim().trimEnd('/').ifEmpty { LlmProvider.defaultBaseUrl(provider) }
            val raw = when (provider.apiStyle) {
                ApiStyle.GEMINI -> fetchGemini(client, apiKey, base, provider)
                ApiStyle.ANTHROPIC -> fetchAnthropic(client, apiKey, base, provider)
                ApiStyle.OLLAMA -> fetchOllama(client, base)
                ApiStyle.OPENAI ->
                    if (provider == LlmProvider.GITHUB) fetchGitHub(client, apiKey, provider)
                    else fetchOpenAiCompatible(client, apiKey, base, provider)
            }
            if (raw.error != null) return raw
            val cleaned = filterLatestWorking(raw.models)
            if (cleaned.isEmpty()) {
                FetchResult(emptyList(), "No working chat models found for this provider")
            } else {
                FetchResult(cleaned, null)
            }
        } catch (t: Throwable) {
            FetchResult(emptyList(), describeError(t))
        }
    }

    // ---------- fetchers ----------

    private fun fetchOpenAiCompatible(
        client: OkHttpClient,
        apiKey: String,
        base: String,
        provider: LlmProvider
    ): FetchResult {
        val builder = Request.Builder()
            .url("$base/models")
            .header("Accept", "application/json")
        if (apiKey.isNotBlank()) builder.header("Authorization", "Bearer $apiKey")
        if (provider == LlmProvider.OPENROUTER || base.contains("openrouter.ai")) {
            builder.header("HTTP-Referer", "https://sia.assistant")
            builder.header("X-Title", "Sia Assistant")
        }
        return executeAndParse(client, builder.build(), provider)
    }

    private fun fetchGitHub(client: OkHttpClient, apiKey: String, provider: LlmProvider): FetchResult {
        val builder = Request.Builder()
            .url("https://models.github.ai/catalog/models")
            .header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28")
        if (apiKey.isNotBlank()) builder.header("Authorization", "Bearer $apiKey")
        return executeAndParse(client, builder.build(), provider)
    }

    private fun fetchAnthropic(
        client: OkHttpClient,
        apiKey: String,
        base: String,
        provider: LlmProvider
    ): FetchResult {
        val out = LinkedHashMap<String, ModelOption>()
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
            collectModels(root, provider, out)
            val obj = if (root.isJsonObject) root.asJsonObject else null
            val hasMore = obj?.get("has_more")?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive?.asBoolean ?: false
            val lastId = obj?.get("last_id")?.takeIf { it.isJsonPrimitive && !it.asJsonPrimitive.isJsonNull }?.asJsonPrimitive?.asString
            if (!hasMore || lastId.isNullOrBlank() || lastId == afterId) break
            afterId = lastId
        }
        return FetchResult(out.values.toList(), null)
    }

    private fun fetchGemini(
        client: OkHttpClient,
        apiKey: String,
        base: String,
        provider: LlmProvider
    ): FetchResult {
        val out = LinkedHashMap<String, ModelOption>()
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
            val arr = if (root.isJsonObject) root.asJsonObject.get("models") else null
            if (arr != null && arr.isJsonArray) {
                for (el in arr.asJsonArray) {
                    if (!el.isJsonObject) continue
                    val o = el.asJsonObject
                    // Only models that support generateContent (chat)
                    val methods = o.get("supportedGenerationMethods")
                    if (methods != null && methods.isJsonArray) {
                        val names = methods.asJsonArray.mapNotNull {
                            if (it.isJsonPrimitive) it.asJsonPrimitive.asString else null
                        }
                        if (!names.contains("generateContent")) continue
                    }
                    val id = o.get("name")?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive?.asString
                        ?.removePrefix("models/")?.trim().orEmpty()
                    if (id.isNotEmpty()) out[id] = ModelOption(id, isFree = true)
                }
            }
            val obj = if (root.isJsonObject) root.asJsonObject else null
            pageToken = obj?.get("nextPageToken")?.takeIf { it.isJsonPrimitive && !it.asJsonPrimitive.isJsonNull }?.asJsonPrimitive?.asString
            if (pageToken.isNullOrBlank()) break
        }
        return FetchResult(out.values.toList(), null)
    }

    private fun fetchOllama(client: OkHttpClient, base: String): FetchResult {
        val request = Request.Builder()
            .url("$base/api/tags")
            .header("Accept", "application/json")
            .build()
        val res = execute(client, request)
        if (res.error != null) return FetchResult(emptyList(), res.error)
        val root = res.json ?: return FetchResult(emptyList(), "Invalid JSON from Ollama")
        val out = LinkedHashMap<String, ModelOption>()
        val arr = if (root.isJsonObject) root.asJsonObject.get("models") else null
        if (arr != null && arr.isJsonArray) {
            for (el in arr.asJsonArray) {
                if (!el.isJsonObject) continue
                val name = el.asJsonObject.get("name")?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive?.asString
                    ?.trim().orEmpty()
                if (name.isNotEmpty()) out[name] = ModelOption(name, isFree = true)
            }
        }
        return FetchResult(out.values.toList(), null)
    }

    private fun executeAndParse(client: OkHttpClient, request: Request, provider: LlmProvider): FetchResult {
        val res = execute(client, request)
        if (res.error != null) return FetchResult(emptyList(), res.error)
        val root = res.json ?: return FetchResult(emptyList(), "Invalid JSON response")
        val out = LinkedHashMap<String, ModelOption>()
        collectModels(root, provider, out)
        if (out.isEmpty()) return FetchResult(emptyList(), "No models found for this key/endpoint")
        return FetchResult(out.values.toList(), null)
    }

    // ---------- parsing ----------

    private fun collectModels(root: JsonElement, provider: LlmProvider, out: MutableMap<String, ModelOption>) {
        val arrays = mutableListOf<JsonElement>()
        when {
            root.isJsonArray -> arrays.add(root)
            root.isJsonObject -> {
                val obj = root.asJsonObject
                for (key in listOf("data", "models", "items")) {
                    val el = obj.get(key)
                    if (el != null && el.isJsonArray) arrays.add(el)
                }
            }
        }
        for (arr in arrays) {
            if (!arr.isJsonArray) continue
            for (el in arr.asJsonArray) {
                val opt = parseModel(el, provider) ?: continue
                out[opt.id] = opt
            }
        }
    }

    private fun parseModel(el: JsonElement, provider: LlmProvider): ModelOption? {
        if (el.isJsonPrimitive) {
            val id = el.asJsonPrimitive.asString.trim().removePrefix("models/")
            if (id.isEmpty()) return null
            return ModelOption(id, isFree = providerHasFreeTier(provider) || looksFreeName(id))
        }
        if (!el.isJsonObject) return null
        val o = el.asJsonObject
        val id = firstString(o, listOf("id", "name", "model", "model_id"))
            ?.removePrefix("models/")?.trim().orEmpty()
        if (id.isEmpty()) return null
        return ModelOption(id, isFree = isModelFree(o, id, provider))
    }

    private fun firstString(o: JsonObject, keys: List<String>): String? {
        for (k in keys) {
            val v = o.get(k) ?: continue
            if (v.isJsonPrimitive && v.asJsonPrimitive.isString) {
                val s = v.asJsonPrimitive.asString.trim()
                if (s.isNotEmpty()) return s
            }
        }
        return null
    }

    /** Free if pricing is zero, id says free, or provider gives free tier access. */
    private fun isModelFree(o: JsonObject, id: String, provider: LlmProvider): Boolean {
        // OpenRouter style pricing metadata
        val pricing = o.get("pricing")
        if (pricing != null && pricing.isJsonObject) {
            val p = pricing.asJsonObject
            val prompt = num(p.get("prompt"))
            val completion = num(p.get("completion"))
            if (prompt != null && completion != null && prompt == 0.0 && completion == 0.0) return true
        }
        // explicit flags some providers return
        val explicit = o.get("is_free") ?: o.get("free")
        if (explicit != null && explicit.isJsonPrimitive) {
            val b = runCatching { explicit.asJsonPrimitive.asBoolean }.getOrDefault(false)
            if (b) return true
        }
        if (looksFreeName(id)) return true
        return providerHasFreeTier(provider)
    }

    private fun num(el: JsonElement?): Double? {
        if (el == null || !el.isJsonPrimitive) return null
        val p = el.asJsonPrimitive
        return runCatching { p.asDouble }.getOrNull()
            ?: runCatching { p.asString.trim().toDouble() }.getOrNull()
    }

    private fun looksFreeName(id: String): Boolean {
        val lower = id.lowercase()
        return lower.endsWith(":free") || lower.contains(":free") || lower.contains("-free") ||
            lower.startsWith("free") || lower.contains("free-")
    }

    private fun providerHasFreeTier(provider: LlmProvider): Boolean = when (provider) {
        LlmProvider.GEMINI, LlmProvider.GROQ, LlmProvider.CEREBRAS, LlmProvider.MISTRAL,
        LlmProvider.GITHUB, LlmProvider.OLLAMA, LlmProvider.LMSTUDIO -> true
        else -> false
    }

    // ---------- filtering: latest & working chat models only ----------

    private fun filterLatestWorking(models: List<ModelOption>): List<ModelOption> {
        return models
            .filter { !isNonChatModel(it.id) }
            .filter { !isObsoleteModel(it.id) }
            .distinctBy { it.id }
            .sortedWith(compareByDescending<ModelOption> { it.isFree }.thenBy { it.id.lowercase() })
    }

    private val nonChatParts = listOf(
        "embed", "embedding", "whisper", "tts", "audio", "speech", "transcribe",
        "moderation", "rerank", "realtime", "imagen", "dall-e", "veo-", "sora",
        "video", "guard", "safeguard", "text-similarity", "text-search",
        "code-search", "computer-use-preview", "omni-moderation", "nova-canvas",
        "nova-reel", "nova-sonic", "nova-premier", "stable-diffusion"
    )

    private val obsoleteParts = listOf(
        "gpt-3.5", "gpt-4-0314", "gpt-4-0613", "gpt-4-32k", "gpt-4-vision-preview",
        "davinci", "curie", "babbage", "ada", "claude-1", "claude-2", "claude-instant",
        "gemini-1.0", "gemini-1.5", "gemini-pro-vision", "llama-2", "llama-1",
        "llama-3-70b", "llama-3-8b", "llama-guard", "mixtral-8x7b", "mixtral-8x22b",
        "mistral-7b", "mistral-8x7b", "qwen-2-", "qwen1.5", "deepseek-v2"
    )

    private fun isNonChatModel(id: String): Boolean {
        val lower = id.lowercase()
        return nonChatParts.any { lower.contains(it) }
    }

    private fun isObsoleteModel(id: String): Boolean {
        val lower = id.lowercase()
        if (obsoleteParts.any { lower.contains(it) }) return true
        // Drop dated snapshots older than 2025-01-01 (keep undated aliases & newer snapshots)
        val date = parseDateSuffix(lower)
        if (date != null && date < 20250101) return true
        return false
    }

    /** Finds a date suffix like -2024-08-06, -20240613 or -0613 (year inferred as 2024). */
    private fun parseDateSuffix(lower: String): Int? {
        Regex("-(20\\d{2})-(\\d{2})-(\\d{2})$").find(lower)?.let { m ->
            return m.groupValues[1].toInt() * 10000 + m.groupValues[2].toInt() * 100 + m.groupValues[3].toInt()
        }
        Regex("-(20\\d{2})(\\d{2})(\\d{2})$").find(lower)?.let { m ->
            return m.groupValues[1].toInt() * 10000 + m.groupValues[2].toInt() * 100 + m.groupValues[3].toInt()
        }
        // OpenAI style -0613 (MMDD) — infer year 2024 for legacy snapshots
        Regex("-(\\d{2})(\\d{2})$").find(lower)?.let { m ->
            val mm = m.groupValues[1].toInt()
            val dd = m.groupValues[2].toInt()
            if (mm in 1..12 && dd in 1..31) return 20240000 + mm * 100 + dd
        }
        return null
    }

    // ---------- http + errors ----------

    private data class RawResponse(val json: JsonElement? = null, val error: String? = null)

    private fun execute(client: OkHttpClient, request: Request): RawResponse {
        return try {
            client.newCall(request).execute().use { response ->
                val text = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    return RawResponse(null, httpErrorMessage(response.code, text))
                }
                RawResponse(JsonParser.parseString(text))
            }
        } catch (t: Throwable) {
            RawResponse(null, describeError(t))
        }
    }

    private fun httpErrorMessage(code: Int, raw: String): String {
        val apiMsg = runCatching {
            val el = JsonParser.parseString(raw)
            if (!el.isJsonObject) return@runCatching null
            val obj = el.asJsonObject
            val err = obj.get("error")
            when {
                err == null -> obj.get("message")?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive?.asString
                err.isJsonObject -> err.asJsonObject.get("message")?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive?.asString
                err.isJsonPrimitive -> err.asJsonPrimitive.asString
                else -> null
            }
        }.getOrNull()
        val hint = when (code) {
            400 -> "Bad request"
            401 -> "Invalid API key"
            402 -> "Payment required / no credits"
            403 -> "Access denied (key not allowed for this model)"
            404 -> "Endpoint not found — check Base URL"
            429 -> "Rate limit reached — try again shortly"
            in 500..599 -> "Provider server error"
            else -> "HTTP $code"
        }
        val detail = (apiMsg ?: raw.replace(Regex("\\s+"), " ")).trim().take(220)
        return if (detail.isBlank()) "$hint (HTTP $code)" else "$hint: $detail"
    }

    private fun describeError(t: Throwable): String {
        val messages = generateSequence(t) { it.cause }
            .mapNotNull { it.message?.trim()?.takeIf { m -> m.isNotEmpty() } }
            .distinct()
            .toList()
        val primary = t.javaClass.simpleName
        return when (t) {
            is java.net.UnknownHostException ->
                "No internet connection or host not found (${t.message ?: "DNS failed"})"
            is java.net.SocketTimeoutException ->
                "Request timed out — try again"
            is java.net.ConnectException ->
                "Could not connect (${t.message ?: "connection refused"}) — check Base URL"
            is javax.net.ssl.SSLException ->
                "Secure connection failed (${t.message ?: "TLS error"})"
            is com.google.gson.JsonParseException ->
                "Invalid response from server (${t.message ?: primary})"
            is IllegalArgumentException ->
                "Invalid URL/parameter — ${t.message ?: "check Base URL"}"
            else -> messages.firstOrNull() ?: "Request failed ($primary)"
        }.trim().ifEmpty { "Request failed ($primary)" }.take(350)
    }
}
