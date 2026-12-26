package com.samira.assistant.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.samira.assistant.R
import com.samira.assistant.util.VoiceController

class MainActivity : AppCompatActivity() {

    private lateinit var adapter: ChatAdapter
    private lateinit var voice: VoiceController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val list = findViewById<RecyclerView>(R.id.recycler)
        val input = findViewById<EditText>(R.id.input)
        val send = findViewById<Button>(R.id.send)
        val mic = findViewById<ImageButton>(R.id.mic)
        val settings = findViewById<Button>(R.id.settings)

        adapter = ChatAdapter()
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter

        val vm: ChatViewModel = ViewModelProvider(this)[ChatViewModel::class.java]
        vm.messages.observe(this) { adapter.submitList(it) }

        voice = VoiceController(applicationContext).apply {
            init()
            onTranscript = { text -> vm.send(text) }
        }

        send.setOnClickListener {
            val text = input.text.toString().trim()
            if (text.isNotEmpty()) {
                input.setText("")
                vm.send(text)
            }
        }
        mic.setOnClickListener { voice.startListening() }
        settings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        lifecycle.addObserver(object : androidx.lifecycle.DefaultLifecycleObserver {
            override fun onStart(owner: androidx.lifecycle.LifecycleOwner) = voice.init()
            override fun onStop(owner: androidx.lifecycle.LifecycleOwner) = voice.stopListening()
        })
    }

    override fun onDestroy() {
        voice.shutdown()
        super.onDestroy()
    }
}
