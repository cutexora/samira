package com.samira.assistant.network

import android.content.Context
import com.google.gson.JsonParser
import com.samira.assistant.data.repository.AppRepository
import com.samira.assistant.domain.model.SearchResult
import com.samira.assistant.domain.usecase.SearchGateway
import com.samira.assistant.domain.usecase.SearchResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class SearchApiImpl(private val context: Context) : SearchGateway {

    private val repository by lazy { AppRepository.getInstance(context) }

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    override suspend fun search(query: String): SearchResponse = withContext(Dispatchers.IO) {
        try {
            if (!repository.getBoolean("web_search_enabled", true)) {
                return@withContext SearchResponse(emptyList(), null)
            }
            val apiKey = repository.getSetting("search_api_key").orEmpty().trim()
            val baseUrl = (repository.getSetting("search_base_url")
                .orEmpty()
                .ifBlank { "https://api.serpapi.com/search" })
                .trimEnd('/')

            if (apiKey.isBlank()) {
                return@withContext SearchResponse(emptyList(), "Search API key not configured")
            }

            val url = "$baseUrl?q=${URLEncoder.encode(query, "UTF-8")}&api_key=${URLEncoder.encode(apiKey, "UTF-8")}&num=5"
            val request = Request.Builder().url(url).get().build()

            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    return@withContext SearchResponse(emptyList(), "Search HTTP ${response.code}")
                }
                val results = parseSearchResults(body)
                SearchResponse(results, null)
            }
        } catch (e: Exception) {
            SearchResponse(emptyList(), e.message ?: "Search error")
        }
    }

    private fun parseSearchResults(raw: String): List<SearchResult> {
        return runCatching {
            val json = JsonParser.parseString(raw).asJsonObject
            val arr = json.getAsJsonArray("results")
                ?: json.getAsJsonArray("organic_results")
                ?: json.getAsJsonArray("items")
                ?: return emptyList()
            arr.mapNotNull { el ->
                val o = el.asJsonObject
                val title = o.get("title")?.asString ?: ""
                val link = o.get("link")?.asString
                    ?: o.get("url")?.asString
                    ?: ""
                val snippet = o.get("snippet")?.asString
                    ?: o.get("description")?.asString
                    ?: ""
                if (link.isBlank()) null else SearchResult(title, link, snippet)
            }
        }.getOrDefault(emptyList())
    }
}
