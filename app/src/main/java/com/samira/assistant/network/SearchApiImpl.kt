package com.samira.assistant.network

import android.content.Context
import com.google.gson.JsonArray
import com.google.gson.JsonParser
import com.samira.assistant.domain.usecase.SearchGateway
import com.samira.assistant.domain.usecase.SearchResponse
import com.samira.assistant.domain.model.SearchResult
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class SearchApiImpl(private val context: Context) : SearchGateway {

    override suspend fun search(query: String): SearchResponse {
        return try {
            val prefs = context.getSharedPreferences("samira_settings", Context.MODE_PRIVATE)
            val apiKey = prefs.getString("search_api_key", "") ?: ""
            val baseUrl = (prefs.getString("search_base_url", "https://api.serpapi.com/search") ?: "https://api.serpapi.com/search").trimEnd('/')

            if (apiKey.isBlank()) {
                return SearchResponse(emptyList(), "Search API key not configured")
            }

            val client = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()

            val url = "$baseUrl?q=${java.net.URLEncoder.encode(query, "UTF-8")}&api_key=$apiKey&num=5"
            val request = Request.Builder().url(url).get().build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    return SearchResponse(emptyList(), "Search HTTP ${response.code}")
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
