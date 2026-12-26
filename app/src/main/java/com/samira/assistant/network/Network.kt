package com.samira.assistant.network

import com.samira.assistant.data.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

object Network {
    private val ok = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val gson = com.google.gson.GsonBuilder().create()

    suspend fun llmChat(
        settings: SettingsStore,
        messages: List<ChatMessage>,
        onStream: ((String) -> Unit)? = null
    ): String = withContext(Dispatchers.IO) {
        val base = normalize(settings.llmBaseUrl)
        val body = gson.toJson(
            ChatCompletionRequest(settings.llmModel, messages)
        ).toRequestBody("application/json".toMediaType())

        val req = Request.Builder()
            .url(base + "chat/completions")
            .header("Authorization", "Bearer ${settings.llmApiKey}")
            .header("Content-Type", "application/json")
            .post(body)
            .build()

        ok.newCall(req).execute().use { resp ->
            val text = resp.body?.string() ?: ""
            if (!resp.isSuccessful) throw Exception("LLM HTTP ${resp.code}: $text")
            val arr = com.google.gson.JsonParser.parseString(text).asJsonObject
                .getAsJsonArray("choices")
            val msg = arr[0].asJsonObject.getAsJsonObject("message")
            msg?.get("content")?.takeIf { it.isJsonPrimitive }?.asString
                ?: (arr[0].asJsonObject.get("text")?.takeIf { it.isJsonPrimitive }?.asString)
                ?: ""
        }
    }

    suspend fun webSearch(settings: SettingsStore, query: String): List<SearchHit> =
        withContext(Dispatchers.IO) {
            if (settings.searchApiKey.isBlank()) return@withContext emptyList()
            val url = buildString {
                append(normalize(settings.searchBaseUrl))
                append("?q=").append(java.net.URLEncoder.encode(query, "UTF-8"))
                append("&api_key=").append(java.net.URLEncoder.encode(settings.searchApiKey, "UTF-8"))
                append("&num=5")
            }
            val req = Request.Builder().url(url).get().build()
            ok.newCall(req).execute().use { resp ->
                val body = resp.body?.string() ?: return@use emptyList()
                SearchParser.parse(body)
            }
        }

    private fun normalize(url: String): String = url.trim().trimEnd('/') + "/"
}
