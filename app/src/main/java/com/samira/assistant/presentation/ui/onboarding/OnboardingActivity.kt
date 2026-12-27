package com.samira.assistant.presentation.ui.onboarding

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.samira.assistant.R
import com.samira.assistant.data.repository.AppRepository
import com.samira.assistant.presentation.ui.main.MainActivity

class OnboardingActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_Samira)
        super.onCreate(savedInstanceState)

        val repository = AppRepository.getInstance(this)
        if (repository.getBoolean("onboarding_done", false)) {
            openMain()
            return
        }

        setContentView(R.layout.activity_onboarding)

        val emblem = findViewById<View>(R.id.onboarding_emblem)
        emblem.alpha = 0f
        emblem.scaleX = 0.8f
        emblem.scaleY = 0.8f
        emblem.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(420)
            .start()

        findViewById<MaterialButton>(R.id.onboarding_continue).setOnClickListener {
            repository.saveBoolean("onboarding_done", true)
            openMain()
        }
    }

    private fun openMain() {
        val intent = Intent(this, MainActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
        finish()
    }
}
