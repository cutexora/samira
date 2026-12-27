package com.samira.assistant.presentation.ui.main

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.samira.assistant.R
import com.samira.assistant.data.repository.AppRepository
import com.samira.assistant.domain.usecase.LlmGateway
import com.samira.assistant.domain.usecase.SearchGateway
import com.samira.assistant.domain.usecase.ChatOrchestratorUseCase
import com.samira.assistant.di.SamiraApp
import com.samira.assistant.service.voice.VoiceController
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {

    private lateinit var adapter: ChatAdapter
    private lateinit var viewModel: MainViewModel
    private lateinit var voice: VoiceController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val app = application as SamiraApp
        val repository = AppRepository.getInstance(this)
        val llmGateway = app.llmGateway
        val searchGateway = app.searchGateway
        val orchestrator = ChatOrchestratorUseCase(llmGateway, searchGateway, SYSTEM_PROMPT)

        viewModel = ViewModelProvider(this, object : ViewModelProvider.Factory {
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                return MainViewModel(application, repository, llmGateway, searchGateway, orchestrator) as T
            }
        })[MainViewModel::class.java]

        val recycler = findViewById<RecyclerView>(R.id.recycler)
        val input = findViewById<EditText>(R.id.input)
        val send = findViewById<Button>(R.id.send)
        val mic = findViewById<ImageButton>(R.id.mic)
        val clear = findViewById<ImageButton>(R.id.clear)
        val settingsBtn = findViewById<Button>(R.id.settings_btn)
        val typingIndicator = findViewById<TextView>(R.id.typing_indicator)

        adapter = ChatAdapter()
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter

        viewModel.messages.observe(this) { items ->
            adapter.submitList(items)
            recycler.scrollToPosition(items.size - 1)
        }
        viewModel.typing.observe(this) { isTyping ->
            typingIndicator.visibility = if (isTyping) View.VISIBLE else View.GONE
        }
        viewModel.error.observe(this) { err ->
            if (err != null) {
                Toast.makeText(this, err, Toast.LENGTH_LONG).show()
                viewModel.error.value = null
            }
        }

        voice = VoiceController(this).apply {
            init()
            onTranscript = { text ->
                runOnUiThread {
                    input.setText(text)
                    send.performClick()
                }
            }
        }

        send.setOnClickListener {
            val text = input.text.toString().trim()
            if (text.isNotEmpty()) {
                input.setText("")
                viewModel.send(text)
            }
        }

        mic.setOnClickListener {
            if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(this, arrayOf(android.Manifest.permission.RECORD_AUDIO), 1001)
            } else {
                voice.startListening()
            }
        }

        clear.setOnClickListener {
            viewModel.clearChat()
        }

        settingsBtn.setOnClickListener {
            val intent = android.content.Intent(this, com.samira.assistant.presentation.ui.settings.SettingsActivity::class.java)
            startActivity(intent)
        }

        lifecycle.addObserver(object : androidx.lifecycle.DefaultLifecycleObserver {
            override fun onStart(owner: androidx.lifecycle.LifecycleOwner) {
                voice.init()
            }
            override fun onStop(owner: androidx.lifecycle.LifecycleOwner) {
                voice.stopListening()
            }
        })
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1001 && grantResults.isNotEmpty() && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            voice.startListening()
        }
    }

    override fun onDestroy() {
        voice.shutdown()
        super.onDestroy()
    }
}
