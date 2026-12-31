package com.sia.assistant.service.voice

import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Free Microsoft Edge Neural TTS (no API key).
 * Returns MP3 audio bytes for the given text and voice, or null on failure.
 * Blocking call — run on a background thread.
 */
class EdgeTts {

    fun synthesize(text: String, voice: String): ByteArray? {
        if (text.isBlank()) return null
        val cleanText = text.take(2500).trim()
        val audio = ByteArrayOutputStream()
        val latch = CountDownLatch(1)
        val failed = java.util.concurrent.atomic.AtomicBoolean(false)

        val gec = generateSecMsGec()
        val connId = UUID.randomUUID().toString().replace("-", "")
        val url = "$WSS_URL?TrustedClientToken=$TRUSTED_CLIENT_TOKEN" +
            "&Sec-MS-GEC=$gec&Sec-MS-GEC-Version=$SEC_MS_GEC_VERSION&ConnectionId=$connId"

        val client = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        val request = Request.Builder()
            .url(url)
            .header("Pragma", "no-cache")
            .header("Cache-Control", "no-cache")
            .header("Origin", "chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold")
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36 Edg/130.0.0.0"
            )
            .build()

        val ws = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                try {
                    webSocket.send(buildSpeechConfig())
                    webSocket.send(buildSsmlMessage(cleanText, voice))
                } catch (e: Exception) {
                    Log.e(TAG, "send failed: ${e.message}")
                    failed.set(true)
                    latch.countDown()
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (text.contains("Path:turn.end")) {
                    webSocket.close(1000, "done")
                    latch.countDown()
                }
            }

            override fun onMessage(webSocket: WebSocket, bytes: okio.ByteString) {
                try {
                    if (bytes.size < 2) return
                    val headerLen = ((bytes[0].toInt() and 0xFF) shl 8) or (bytes[1].toInt() and 0xFF)
                    val totalHeader = 2 + headerLen
                    if (bytes.size <= totalHeader) return
                    val header = bytes.substring(2, totalHeader).utf8()
                    if (header.contains("Path:audio")) {
                        val payload = bytes.substring(totalHeader).toByteArray()
                        if (payload.isNotEmpty()) audio.write(payload)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "chunk parse error: ${e.message}")
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.e(TAG, "websocket failure: ${t.message}")
                failed.set(true)
                latch.countDown()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                latch.countDown()
            }
        })

        latch.await(50, TimeUnit.SECONDS)
        runCatching { ws.cancel() }
        runCatching { client.dispatcher.executorService.shutdown() }

        val out = audio.toByteArray()
        return if (!failed.get() && out.isNotEmpty()) out else null
    }

    private fun buildSpeechConfig(): String {
        val ts = timestamp()
        val config = "{\"context\":{\"synthesis\":{\"audio\":{\"metadataoptions\":" +
            "{\"sentenceBoundaryEnabled\":\"false\",\"wordBoundaryEnabled\":\"false\"}," +
            "\"outputFormat\":\"audio-24khz-48kbitrate-mono-mp3\"}}}}"
        return "X-Timestamp:$ts\r\n" +
            "Content-Type:application/json; charset=utf-8\r\n" +
            "Path:speech.config\r\n\r\n" +
            config
    }

    private fun buildSsmlMessage(text: String, voice: String): String {
        val reqId = UUID.randomUUID().toString().replace("-", "")
        val ts = timestamp()
        val escaped = escapeXml(text)
        val ssml = "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='en-US'>" +
            "<voice name='$voice'>" +
            "<prosody pitch='+0Hz' rate='+0%' volume='+0%'>$escaped</prosody>" +
            "</voice></speak>"
        return "X-RequestId:$reqId\r\n" +
            "Content-Type:application/ssml+xml\r\n" +
            "X-Timestamp:${ts}Z\r\n" +
            "Path:ssml\r\n\r\n" +
            ssml
    }

    private fun timestamp(): String {
        val fmt = SimpleDateFormat(
            "EEE MMM dd yyyy HH:mm:ss 'GMT+0000 (Coordinated Universal Time)'",
            Locale.US
        )
        fmt.timeZone = TimeZone.getTimeZone("GMT")
        return fmt.format(Date())
    }

    private fun escapeXml(text: String): String {
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }

    private fun generateSecMsGec(): String {
        var ticks = System.currentTimeMillis() / 1000.0 + 11644473600.0
        ticks -= ticks % 300
        ticks *= 10000000.0
        val str = String.format(Locale.US, "%.0f", ticks) + TRUSTED_CLIENT_TOKEN
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest(str.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { String.format(Locale.US, "%02X", it) }
    }

    companion object {
        private const val TAG = "EdgeTts"
        private const val WSS_URL =
            "wss://speech.platform.bing.com/consumer/speech/synthesize/readaloud/edge/v1"
        private const val TRUSTED_CLIENT_TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4"
        private const val SEC_MS_GEC_VERSION = "1-130.0.2849.68"
    }
}
