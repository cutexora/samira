package com.samira.assistant.presentation.ui.main

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.view.animation.AnimationUtils
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.samira.assistant.R
import com.samira.assistant.data.repository.AppRepository
import com.samira.assistant.di.SamiraApp
import com.samira.assistant.presentation.ui.settings.SettingsActivity
import com.samira.assistant.presentation.ui.sheets.MemoryBottomSheet
import com.samira.assistant.presentation.ui.sheets.RemindersBottomSheet
import com.samira.assistant.service.voice.VoiceController

class MainActivity : AppCompatActivity() {

    private lateinit var adapter: ChatAdapter
    private lateinit var viewModel: MainViewModel
    private lateinit var voice: VoiceController

    private lateinit var headerSubtitle: TextView
    private lateinit var statusDot: View
    private lateinit var micBtn: ImageButton
    private lateinit var voiceBanner: LinearLayout
    private lateinit var voiceBannerText: TextView
    private lateinit var typingIndicator: LinearLayout

    private val dotAnimators = mutableListOf<ObjectAnimator>()
    private var defaultSubtitle: String = "Online"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val app = application as SamiraApp
        val repository = AppRepository.getInstance(this)

        viewModel = ViewModelProvider(this, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return MainViewModel(application, repository, app.llmGateway, app.searchGateway) as T
            }
        })[MainViewModel::class.java]

        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        headerSubtitle = findViewById(R.id.header_subtitle)
        statusDot = findViewById(R.id.status_dot)
        val recycler = findViewById<RecyclerView>(R.id.recycler)
        val emptyState = findViewById<ScrollView>(R.id.empty_state)
        val input = findViewById<EditText>(R.id.input)
        val send = findViewById<ImageButton>(R.id.send)
        micBtn = findViewById(R.id.mic)
        voiceBanner = findViewById(R.id.voice_banner)
        voiceBannerText = findViewById(R.id.voice_banner_text)
        typingIndicator = findViewById(R.id.typing_indicator)

        // Setup Toolbar Menu
        val autoSpeakItem = toolbar.menu.findItem(R.id.action_auto_speak)
        autoSpeakItem?.isChecked = viewModel.isAutoSpeakEnabled()

        toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_settings -> {
                    startActivity(Intent(this, SettingsActivity::class.java))
                    true
                }
                R.id.action_reminders -> {
                    RemindersBottomSheet().show(supportFragmentManager, "reminders")
                    true
                }
                R.id.action_memory -> {
                    MemoryBottomSheet().show(supportFragmentManager, "memory")
                    true
                }
                R.id.action_auto_speak -> {
                    val newVal = !item.isChecked
                    item.isChecked = newVal
                    viewModel.setAutoSpeakEnabled(newVal)
                    if (!newVal) voice.stop()
                    true
                }
                R.id.action_clear_chat -> {
                    confirmClearChat()
                    true
                }
                else -> false
            }
        }

        // Quick Action Chips
        findViewById<Chip>(R.id.chip_reminders).setOnClickListener {
            RemindersBottomSheet().show(supportFragmentManager, "reminders")
        }
        findViewById<Chip>(R.id.chip_memory).setOnClickListener {
            MemoryBottomSheet().show(supportFragmentManager, "memory")
        }
        findViewById<Chip>(R.id.chip_clear).setOnClickListener {
            confirmClearChat()
        }

        // Empty State Prompt Cards
        val promptBindings = listOf(
            R.id.prompt_card_1 to getString(R.string.prompt_1),
            R.id.prompt_card_2 to getString(R.string.prompt_2),
            R.id.prompt_card_3 to getString(R.string.prompt_3),
            R.id.prompt_card_4 to getString(R.string.prompt_4)
        )
        promptBindings.forEach { (id, promptText) ->
            findViewById<MaterialCardView>(id).setOnClickListener {
                viewModel.send(promptText)
            }
        }

        // Chat RecyclerView
        adapter = ChatAdapter(onSpeakClick = { text ->
            if (voice.isSpeaking()) voice.stop() else voice.speak(text)
        })
        val lm = LinearLayoutManager(this).apply { stackFromEnd = true }
        recycler.layoutManager = lm
        recycler.adapter = adapter

        // Observers
        viewModel.messages.observe(this) { items ->
            adapter.submitList(items) {
                if (items.isNotEmpty()) {
                    recycler.smoothScrollToPosition(items.size - 1)
                }
            }
            val isEmpty = items.isEmpty()
            emptyState.visibility = if (isEmpty) View.VISIBLE else View.GONE
            recycler.visibility = if (isEmpty) View.GONE else View.VISIBLE
        }

        viewModel.typing.observe(this) { isTyping ->
            typingIndicator.visibility = if (isTyping) View.VISIBLE else View.GONE
            if (isTyping) startTypingDots() else stopTypingDots()
        }

        viewModel.providerSubtitle.observe(this) { subtitle ->
            defaultSubtitle = subtitle
            if (!voice.isListening && !voice.isSpeaking()) {
                headerSubtitle.text = subtitle
            }
        }

        viewModel.speakEvent.observe(this) { reply ->
            if (!reply.isNullOrBlank()) {
                voice.speak(reply)
                viewModel.clearSpeakEvent()
            }
        }

        viewModel.error.observe(this) { err ->
            if (err != null) {
                Toast.makeText(this, err, Toast.LENGTH_LONG).show()
                viewModel.clearError()
            }
        }

        // Voice Controller
        voice = VoiceController(this).apply {
            init()
            onTranscript = { text ->
                input.setText("")
                viewModel.send(text)
            }
            onPartialTranscript = { partial ->
                voiceBannerText.text = partial
            }
            onListeningChange = { listening ->
                updateListeningUi(listening)
            }
            onError = { msg ->
                Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
            }
            onTtsStart = {
                headerSubtitle.text = getString(R.string.status_speaking)
            }
            onTtsEnd = {
                if (!voice.isListening) headerSubtitle.text = defaultSubtitle
            }
        }

        // Send Button & Keyboard Action
        val submitMessage = {
            val text = input.text.toString().trim()
            if (text.isNotEmpty()) {
                input.setText("")
                viewModel.send(text)
            }
        }
        send.setOnClickListener { submitMessage() }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                submitMessage()
                true
            } else {
                false
            }
        }

        // Mic Button & Voice Banner Stop
        micBtn.setOnClickListener {
            if (voice.isListening) {
                voice.stopListening()
            } else {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    ActivityCompat.requestPermissions(
                        this,
                        arrayOf(Manifest.permission.RECORD_AUDIO),
                        REQ_MIC
                    )
                } else {
                    voice.startListening()
                }
            }
        }
        voiceBanner.setOnClickListener { voice.stopListening() }

        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                voice.init()
            }

            override fun onResume(owner: LifecycleOwner) {
                viewModel.loadConfig()
                toolbar.menu.findItem(R.id.action_auto_speak)?.isChecked = viewModel.isAutoSpeakEnabled()
            }

            override fun onStop(owner: LifecycleOwner) {
                voice.stopListening()
                stopTypingDots()
            }
        })
    }

    private fun updateListeningUi(listening: Boolean) {
        if (listening) {
            voiceBanner.visibility = View.VISIBLE
            voiceBannerText.text = getString(R.string.voice_tap_to_stop)
            headerSubtitle.text = getString(R.string.status_listening)
            micBtn.setBackgroundResource(R.drawable.bg_circle_mic_active)
            micBtn.setImageResource(R.drawable.ic_stop)
            micBtn.imageTintList = ContextCompat.getColorStateList(this, android.R.color.white)
            micBtn.startAnimation(AnimationUtils.loadAnimation(this, R.anim.pulse))
        } else {
            voiceBanner.visibility = View.GONE
            headerSubtitle.text = defaultSubtitle
            micBtn.clearAnimation()
            micBtn.setBackgroundResource(R.drawable.bg_circle_mic_idle)
            micBtn.setImageResource(R.drawable.ic_mic)
            micBtn.imageTintList = ContextCompat.getColorStateList(this, R.color.samira_primary)
        }
    }

    private fun startTypingDots() {
        stopTypingDots()
        val dots = listOf(
            findViewById<View>(R.id.typing_dot_1),
            findViewById<View>(R.id.typing_dot_2),
            findViewById<View>(R.id.typing_dot_3)
        )
        dots.forEachIndexed { index, dot ->
            val anim = ObjectAnimator.ofFloat(dot, "alpha", 0.3f, 1.0f).apply {
                duration = 520
                startDelay = (index * 160).toLong()
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                start()
            }
            dotAnimators.add(anim)
        }
    }

    private fun stopTypingDots() {
        dotAnimators.forEach { it.cancel() }
        dotAnimators.clear()
    }

    private fun confirmClearChat() {
        if (viewModel.messages.value.isNullOrEmpty()) return
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.clear_chat_title)
            .setMessage(R.string.clear_chat_message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.clear_chat) { _, _ ->
                viewModel.clearChat()
            }
            .show()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MIC && grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            voice.startListening()
        } else if (requestCode == REQ_MIC) {
            Toast.makeText(this, R.string.permission_microphone, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        stopTypingDots()
        voice.shutdown()
        super.onDestroy()
    }

    companion object {
        private const val REQ_MIC = 1001
    }
}
