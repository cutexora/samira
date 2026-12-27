package com.samira.assistant.service.phone

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.telephony.SmsManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.samira.assistant.domain.usecase.PhoneGateway

class PhoneControlService : Service(), PhoneGateway {

    private var context: Context? = null

    override fun onCreate() {
        super.onCreate()
        context = this
        Log.d("PhoneControlService", "Phone control service started")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override suspend fun sendSms(to: String, body: String): Boolean {
        val ctx = context ?: return false
        if (ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.SEND_SMS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            Log.w("PhoneControlService", "SMS permission not granted")
            return false
        }
        return try {
            SmsManager.getDefault().sendTextMessage(to, null, body, null, null)
            true
        } catch (e: Exception) {
            Log.e("PhoneControlService", "SMS error", e)
            false
        }
    }

    override suspend fun call(number: String): Boolean {
        val ctx = context ?: return false
        if (ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.CALL_PHONE) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            Log.w("PhoneControlService", "Call permission not granted")
            return false
        }
        return try {
            ctx.startActivity(
                android.content.Intent(android.content.Intent.ACTION_CALL)
                    .setData(android.net.Uri.parse("tel:$number"))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        } catch (e: Exception) {
            Log.e("PhoneControlService", "Call error", e)
            false
        }
    }

    override suspend fun openApp(query: String): Boolean {
        val ctx = context ?: return false
        return try {
            val pm = ctx.packageManager
            val packages = pm.getInstalledPackages(0)
            val target = packages.firstOrNull {
                it.packageName.contains(query, ignoreCase = true) ||
                    pm.getApplicationLabel(
                        pm.getApplicationInfo(it.packageName, 0)
                    ).contains(query, ignoreCase = true)
            }?.packageName
            if (target == null) return false
            val i = pm.getLaunchIntentForPackage(target)
            if (i == null) false else {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(i)
                true
            }
        } catch (e: Exception) {
            Log.e("PhoneControlService", "Open app error", e)
            false
        }
    }

    override suspend fun volume(direction: Int, level: Int?): Boolean {
        val ctx = context ?: return false
        return try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            if (level != null) {
                am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, level, 0)
            } else {
                val cur = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
                am.setStreamVolume(
                    android.media.AudioManager.STREAM_MUSIC,
                    (cur + direction).coerceIn(0, am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)),
                    0
                )
            }
            true
        } catch (e: Exception) {
            Log.e("PhoneControlService", "Volume error", e)
            false
        }
    }

    override suspend fun openSettings(kind: String): Boolean {
        val ctx = context ?: return false
        val i = when (kind.lowercase()) {
            "wifi" -> android.content.Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)
            "bluetooth" -> android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)
            "brightness" -> android.content.Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS)
            "quiet" -> android.content.Intent(android.provider.Settings.ACTION_SOUND_SETTINGS)
            "location" -> android.content.Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            "apps" -> android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(android.net.Uri.parse("package:${ctx.packageName}"))
            else -> android.content.Intent(android.provider.Settings.ACTION_SETTINGS)
        }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return try {
            ctx.startActivity(i)
            true
        } catch (e: Exception) {
            Log.e("PhoneControlService", "Settings error", e)
            false
        }
    }

    override suspend fun tapText(text: String): Boolean {
        return com.samira.assistant.service.accessibility.ScreenAutomation.tap(text)
    }

    override suspend fun typeText(text: String): Boolean {
        return com.samira.assistant.service.accessibility.ScreenAutomation.type(text)
    }
}
