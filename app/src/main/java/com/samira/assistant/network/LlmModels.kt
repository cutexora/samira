package com.samira.assistant.network

import com.google.gson.annotations.SerializedName

data class ChatCompletionRequest(
    @SerializedName("model") val model: String,
    @SerializedName("messages") val messages: List<ChatMessage>,
    @SerializedName("temperature") val temperature: Double = 0.7
)

data class ChatMessage(val role: String, val content: String)

data class ChatCompletionResponse(
    @SerializedName("choices") val choices: List<Choice>?
) {
    data class Choice(val message: ChatMessage?)
}

data class SearchResponse(
    val results: List<SearchResult>? = null
)

data class SearchResult(
    val title: String? = null,
    val link: String? = null,
    val snippet: String? = null
)
