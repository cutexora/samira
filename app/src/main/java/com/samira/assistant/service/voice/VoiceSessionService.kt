package com.samira.assistant.service.voice

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.samira.assistant.R
import com.samira.assistant.service.notification.NotificationHelper

class VoiceSessionService : Service() {

    private lateinit var voiceController: VoiceController

    override fun onCreate() {
        super.onCreate()
        voiceController = VoiceController(this)
        voiceController.init()
        startForeground(1001, NotificationHelper.buildVoiceNotification(this))
        Log.d("VoiceSessionService", "Voice session started")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        voiceController.shutdown()
        stopForeground(true)
        Log.d("VoiceSessionService", "Voice session destroyed")
    }
}
