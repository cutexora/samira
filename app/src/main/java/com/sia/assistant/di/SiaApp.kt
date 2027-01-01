package com.sia.assistant.di

import android.app.Application
import com.sia.assistant.domain.usecase.LlmGateway
import com.sia.assistant.domain.usecase.SearchGateway
import com.sia.assistant.network.DeepSeekClient
import com.sia.assistant.network.MultiProviderLlmApi
import com.sia.assistant.network.SearchApiImpl

class SiaApp : Application() {

    val deepSeek: DeepSeekClient by lazy { DeepSeekClient(this) }

    val llmGateway: LlmGateway = MultiProviderLlmApi(this)
    val searchGateway: SearchGateway = SearchApiImpl(this)
}
