package com.samira.assistant.di

import android.app.Application
import com.samira.assistant.domain.gateway.LlmGateway
import com.samira.assistant.domain.gateway.SearchGateway
import com.samira.assistant.network.MultiProviderLlmApi
import com.samira.assistant.network.SearchApiImpl

class SamiraApp : Application() {

    lateinit var llmGateway: LlmGateway
        private set
    lateinit var searchGateway: SearchGateway
        private set

    override fun onCreate() {
        super.onCreate()
        llmGateway = MultiProviderLlmApi(this)
        searchGateway = SearchApiImpl(this)
    }
}
