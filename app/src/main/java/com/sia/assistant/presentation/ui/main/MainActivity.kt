package com.sia.assistant.presentation.ui.main

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.sia.assistant.R
import com.sia.assistant.data.repository.AppRepository
import com.sia.assistant.di.SiaApp
import com.sia.assistant.presentation.ui.login.LoginActivity
import com.sia.assistant.presentation.ui.settings.SettingsActivity
import com.sia.assistant.service.voice.VoiceController

class MainActivity : AppCompatActivity() {

    private lateinit var adapter: ChatAdapter
    private lateinit var sessionAdapter: SessionAdapter
    private lateinit var viewModel: MainViewModel
    private lateinit var voice: VoiceController
    private lateinit var repository: AppRepository
    private lateinit var drawerLayout: DrawerLayout

    private lateinit var sendBtn: ImageButton
    private lateinit var input: EditText
    private lateinit var typingIndicator: View
    private lateinit var emptyState: ScrollView
    private lateinit var recycler: RecyclerView
    private lateinit var userNameView: TextView
    private lateinit var userAvatar: TextView

    private val dotAnimators = mutableListOf<ObjectAnimator>()
    private var loginPrompted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val app = application as SiaApp
        repository = AppRepository.getInstance(this)

        viewModel = ViewModelProvider(this, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return MainViewModel(application, repository, app.deepSeek) as T
            }
        })[MainViewModel::class.java]

        drawerLayout = findViewById(R.id.drawer_layout)
        sendBtn = findViewById(R.id.send)
        input = findViewById(R.id.input)
        typingIndicator = findViewById(R.id.typing_indicator)
        emptyState = findViewById(R.id.empty_state)
        recycler = findViewById(R.id.recycler)
        userNameView = findViewById(R.id.user_name)
        userAvatar = findViewById(R.id.user_avatar)
        val chipThink = findViewById<Chip>(R.id.chip_think)
        val chipSearch = findViewById<Chip>(R.id.chip_search)

        // ----- Top bar -----
        findViewById<View>(R.id.btn_menu).setOnClickListener {
            viewModel.loadSessions()
            drawerLayout.openDrawer(GravityCompat.START)
        }
        findViewById<View>(R.id.btn_new_chat).setOnClickListener {
            viewModel.newChat()
            input.setText("")
            if (drawerLayout.isDrawerOpen(GravityCompat.START)) drawerLayout.closeDrawer(GravityCompat.START)
        }

        // ----- Think / Search chips -----
        chipThink.isChecked = repository.getBoolean("thinking_enabled", false)
        chipSearch.isChecked = repository.getBoolean("web_search_enabled", true)
        chipThink.setOnCheckedChangeListener { _, checked ->
            repository.saveBoolean("thinking_enabled", checked)
        }
        chipSearch.setOnCheckedChangeListener { _, checked ->
            repository.saveBoolean("web_search_enabled", checked)
        }

        // ----- Chat list -----
        adapter = ChatAdapter()
        recycler.layoutManager = LinearLayoutManager(this).apply { stackFromEnd = true }
        recycler.adapter = adapter

        // ----- Sessions drawer -----
        sessionAdapter = SessionAdapter { session ->
            drawerLayout.closeDrawer(GravityCompat.START)
            viewModel.openSession(session.id)
        }
        findViewById<RecyclerView>(R.id.drawer_sessions).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = sessionAdapter
        }
        findViewById<View>(R.id.drawer_user_row).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<View>(R.id.btn_drawer_settings).setOnClickListener {
            drawerLayout.closeDrawer(GravityCompat.START)
            startActivity(Intent(this, SettingsActivity::class.java))
        }

        // ----- Observers -----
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

        viewModel.sessions.observe(this) { rows ->
            sessionAdapter.submitList(rows)
        }

        viewModel.openingSession.observe(this) { opening ->
            if (opening) {
                typingIndicator.visibility = View.VISIBLE
                startTypingDots()
            } else if (viewModel.typing.value != true) {
                typingIndicator.visibility = View.GONE
                stopTypingDots()
            }
        }

        viewModel.speakEvent.observe(this) { reply ->
            if (!reply.isNullOrBlank()) {
                voice.speak(reply)
                viewModel.clearSpeakEvent()
            }
        }

        viewModel.loginNeeded.observe(this) { needed ->
            if (needed) {
                loginPrompted = true
                viewModel.consumeLoginNeeded()
                startActivity(Intent(this, LoginActivity::class.java))
            }
        }

        viewModel.error.observe(this) { err ->
            if (err != null) {
                Toast.makeText(this, err, Toast.LENGTH_LONG).show()
                viewModel.clearError()
            }
        }

        // Silent voice controller (only used when auto-speak is enabled in Settings)
        voice = VoiceController(this).apply { init() }

        // ----- Input & send -----
        val submitMessage = {
            val text = input.text.toString().trim()
            if (text.isNotEmpty()) {
                input.setText("")
                viewModel.send(text)
            }
        }
        sendBtn.setOnClickListener { submitMessage() }

        // ----- Back handling (close drawer first) -----
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
                    drawerLayout.closeDrawer(GravityCompat.START)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                voice.init()
            }

            override fun onResume(owner: LifecycleOwner) {
                viewModel.loadConfig()
                updateUserUi()
                val app = application as SiaApp
                if (app.deepSeek.isLoggedIn()) {
                    viewModel.loadSessions()
                } else if (!loginPrompted) {
                    loginPrompted = true
                    startActivity(Intent(this@MainActivity, LoginActivity::class.java))
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                stopTypingDots()
            }
        })
    }

    private fun updateUserUi() {
        val name = viewModel.userName()
        userNameView.text = name
        userAvatar.text = name.trim().firstOrNull()?.uppercase() ?: "S"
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

    override fun onDestroy() {
        stopTypingDots()
        voice.shutdown()
        super.onDestroy()
    }
}
