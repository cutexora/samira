package com.samira.assistant.network

data class SearchHit(val title: String, val link: String, val snippet: String)

/**
 * Parses a provider response loosely so we don't need a strict schema.
 * Looks for a top-level results/organic_results/items array with title/link/snippet.
 */
object SearchParser {
    fun parse(raw: String): List<SearchHit> {
        return runCatching {
            val json = com.google.gson.JsonParser.parseString(raw).asJsonObject
            val arr = json.getAsJsonArray("results")
                ?: json.getAsJsonArray("organic_results")
                ?: json.getAsJsonArray("items")
                ?: return emptyList()
            arr.mapNotNull { el ->
                val o = el.asJsonObject
                val title = o.get("title")?.takeIf { it.isJsonPrimitive }?.asString ?: ""
                val link = o.get("link")?.takeIf { it.isJsonPrimitive }?.asString
                    ?: o.get("url")?.takeIf { it.isJsonPrimitive }?.asString
                    ?: ""
                val snippet = o.get("snippet")?.takeIf { it.isJsonPrimitive }?.asString
                    ?: o.get("description")?.takeIf { it.isJsonPrimitive }?.asString
                    ?: ""
                if (link.isEmpty()) null else SearchHit(title, link, snippet)
            }
        }.getOrDefault(emptyList())
    }
}
