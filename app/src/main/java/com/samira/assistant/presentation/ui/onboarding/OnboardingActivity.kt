package com.samira.assistant.presentation.ui.onboarding

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.samira.assistant.R
import com.samira.assistant.data.repository.AppRepository
import com.samira.assistant.presentation.ui.main.MainActivity

class OnboardingActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_onboarding)

        val repository = AppRepository.getInstance(this)

        val title = findViewById<TextView>(R.id.onboarding_title)
        val subtitle = findViewById<TextView>(R.id.onboarding_subtitle)
        val continueBtn = findViewById<Button>(R.id.onboarding_continue)

        title.text = getString(R.string.app_name)
        subtitle.text = getString(R.string.onboarding_subtitle)

        continueBtn.setOnClickListener {
            val intent = Intent(this, MainActivity::class.java)
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
            finish()
        }
    }
}
