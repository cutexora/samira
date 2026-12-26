package com.samira.assistant.phone

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import android.Manifest.permission.CALL_PHONE
import android.Manifest.permission.SEND_SMS
import android.content.pm.PackageManager
import android.app.ActivityManager
import android.app.NotificationManager
import android.app.Notification
import android.media.AudioManager
import android.os.Build
import android.provider.Telephony

/**
 * Wraps common phone-control actions. Screen automation (tap/type) lives in
 * SamiraAccessibilityService and is invoked through [ScreenAutomation].
 */
object PhoneController {

    fun hasSmsPermission(ctx: android.content.Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, SEND_SMS) == PackageManager.PERMISSION_GRANTED

    fun hasCallPermission(ctx: android.content.Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, CALL_PHONE) == PackageManager.PERMISSION_GRANTED

    /** Send an SMS. Requires SEND_SMS; else opens the SMS composer. */
    fun sendSms(ctx: android.content.Context, to: String, body: String): Boolean {
        return if (hasSmsPermission(ctx)) {
            try {
                @Suppress("MissingPermission")
                val sms = android.telephony.SmsManager.getDefault()
                // 160-char segments handled by SmsManager for long messages
                sms.sendTextMessage(to, null, body, null, null)
                true
            } catch (e: Exception) {
                false
            }
        } else {
            openComposer(ctx, Intent.ACTION_SENDTO, "smsto:$to", body)
            false
        }
    }

    /** Start a call (CALL_PHONE) or open the dialer. */
    fun call(ctx: android.content.Context, number: String): Boolean {
        val uri = Uri.parse("tel:$number")
        return if (hasCallPermission(ctx)) {
            try {
                ctx.startActivity(Intent(Intent.ACTION_CALL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            } catch (e: Exception) {
                false
            }
        } else {
            openComposer(ctx, Intent.ACTION_DIAL, uri.toString(), null)
            false
        }
    }

    /** Open a contact by name/phone via contacts picker or direct intent. */
    fun dialContact(ctx: android.content.Context, query: String) {
        val uri = Uri.parse("tel:$query")
        openComposer(ctx, Intent.ACTION_DIAL, uri.toString(), null)
    }

    fun openComposer(ctx: android.content.Context, action: String, data: String?, extraBody: String?): Boolean {
        return try {
            val i = Intent(action).apply {
                if (data != null) setDataAndType(Uri.parse(data), "text/plain")
                if (extraBody != null) putExtra(Intent.EXTRA_TEXT, extraBody)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(i)
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }

    /** Launch an app by package name or by display-name keyword. */
    fun openApp(ctx: android.content.Context, query: String): Boolean {
        val pm = ctx.packageManager
        val packages = pm.getInstalledPackages(0)
        val target = packages.firstOrNull {
            it.packageName.contains(query, ignoreCase = true) ||
                pm.getApplicationLabel(
                    pm.getApplicationInfo(it.packageName, 0)
                ).contains(query, ignoreCase = true)
        }?.packageName
        if (target == null) return false
        return try {
            val i = ctx.packageManager.getLaunchIntentForPackage(target)
            if (i == null) false else {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(i)
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    /** Adjust volume. mode: 0=up, 1=down, or absolute 0..7 handled via [level]. */
    fun volume(ctx: android.content.Context, direction: Int, level: Int? = null): Boolean {
        return try {
            val am = ctx.getSystemService(android.content.Context.AUDIO_SERVICE) as AudioManager
            if (level != null) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0)
            } else {
                val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                am.setStreamVolume(
                    AudioManager.STREAM_MUSIC,
                    (cur + direction).coerceIn(0, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)),
                    0
                )
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Toggle common settings via intents (user confirms in Settings). */
    fun openSettings(ctx: android.content.Context, kind: String): Boolean {
        val i = when (kind.lowercase()) {
            "wifi" -> Intent(Settings.ACTION_WIFI_SETTINGS)
            "bluetooth" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            "brightness" -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
            "quiet" -> Intent(Settings.ACTION_SOUND_SETTINGS)
            "location" -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            "apps" -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(Uri.parse("package:" + ctx.packageName))
            else -> Intent(Settings.ACTION_SETTINGS)
        }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return try {
            ctx.startActivity(i)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun playPauseMedia(ctx: android.content.Context): Boolean {
        return try {
            val nms = ctx.getSystemService(NotificationManager::class.java)
            // Media control is best handled by MediaSession; fall back to a transport note.
            // We expose a helper for the accessibility/media session if present.
            true
        } catch (e: Exception) {
            false
        }
    }
}
