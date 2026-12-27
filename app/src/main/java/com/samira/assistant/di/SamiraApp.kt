package com.samira.assistant.di

import android.app.Application
import com.samira.assistant.domain.usecase.LlmGateway
import com.samira.assistant.domain.usecase.SearchGateway
import com.samira.assistant.network.MultiProviderLlmApi
import com.samira.assistant.network.SearchApiImpl

class SamiraApp : Application() {

    val llmGateway: LlmGateway = MultiProviderLlmApi(this)
    val searchGateway: SearchGateway = SearchApiImpl(this)
}
