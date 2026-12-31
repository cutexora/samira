package com.sia.assistant.service.voice

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.io.File
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class VoiceController(private val context: Context) {

    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady: Boolean = false
    private var mediaPlayer: MediaPlayer? = null
    private val edgeTts = EdgeTts()
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    var onTranscript: ((String) -> Unit)? = null
    var onPartialTranscript: ((String) -> Unit)? = null
    var onListeningChange: ((Boolean) -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    var onTtsStart: (() -> Unit)? = null
    var onTtsEnd: (() -> Unit)? = null

    var isListening: Boolean = false
        private set

    fun init() {
        if (recognizer != null) return
        recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: android.os.Bundle?) {
                    isListening = true
                    mainHandler.post { onListeningChange?.invoke(true) }
                }
                override fun onBeginningOfSpeech() {
                    isListening = true
                    mainHandler.post { onListeningChange?.invoke(true) }
                }
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    isListening = false
                    mainHandler.post { onListeningChange?.invoke(false) }
                }
                override fun onError(error: Int) {
                    isListening = false
                    mainHandler.post { onListeningChange?.invoke(false) }
                    val msg = mapSpeechError(error)
                    if (msg != null) mainHandler.post { onError?.invoke(msg) }
                    Log.e("VoiceController", "Speech error: $error ($msg)")
                }
                override fun onResults(results: android.os.Bundle?) {
                    isListening = false
                    mainHandler.post { onListeningChange?.invoke(false) }
                    val rs = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = rs?.firstOrNull().orEmpty()
                    if (text.isNotBlank()) {
                        mainHandler.post { onTranscript?.invoke(text) }
                    }
                }
                override fun onPartialResults(partial: android.os.Bundle?) {
                    val rs = partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = rs?.firstOrNull().orEmpty()
                    if (text.isNotBlank()) mainHandler.post { onPartialTranscript?.invoke(text) }
                }
                override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
            })
        }
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.language = Locale.forLanguageTag("en-IN")
                tts?.setPitch(1.05f)
                tts?.setSpeechRate(1.0f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        mainHandler.post { onTtsStart?.invoke() }
                    }
                    override fun onDone(utteranceId: String?) {
                        mainHandler.post { onTtsEnd?.invoke() }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        mainHandler.post { onTtsEnd?.invoke() }
                    }
                })
            } else {
                Log.e("VoiceController", "TTS init failed: $status")
            }
        }
    }

    fun startListening() {
        val r = recognizer ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        }
        try {
            r.startListening(intent)
            isListening = true
            mainHandler.post { onListeningChange?.invoke(true) }
        } catch (e: Exception) {
            isListening = false
            mainHandler.post { onListeningChange?.invoke(false) }
            Log.e("VoiceController", "startListening error", e)
        }
    }

    fun stopListening() {
        executor.execute {
            runCatching { recognizer?.stopListening() }
            mainHandler.post {
                isListening = false
                onListeningChange?.invoke(false)
            }
        }
    }

    /** Speaks with Sia's natural neural female voice (Edge TTS). Falls back to Android TTS offline. */
    fun speak(text: String) {
        if (text.isBlank()) return
        val clean = sanitizeForSpeech(text)
        if (clean.isBlank()) return
        stopSpeakingInternal()
        mainHandler.post { onTtsStart?.invoke() }
        executor.execute {
            val voice = context.getSharedPreferences("sia_app", Context.MODE_PRIVATE)
                .getString("set_voice_name", DEFAULT_VOICE) ?: DEFAULT_VOICE
            val audio = try {
                edgeTts.synthesize(clean, voice)
            } catch (e: Exception) {
                Log.e("VoiceController", "EdgeTts error: ${e.message}")
                null
            }
            if (audio != null && audio.isNotEmpty()) {
                try {
                    val file = File(context.cacheDir, "sia_tts_${System.currentTimeMillis()}.mp3")
                    file.writeBytes(audio)
                    mainHandler.post {
                        try {
                            val mp = MediaPlayer()
                            mp.setDataSource(file.absolutePath)
                            mp.setOnCompletionListener {
                                onTtsEnd?.invoke()
                                safeRelease(it)
                                file.delete()
                            }
                            mp.setOnErrorListener { player, _, _ ->
                                onTtsEnd?.invoke()
                                safeRelease(player)
                                file.delete()
                                true
                            }
                            mp.prepare()
                            mp.start()
                            mediaPlayer = mp
                        } catch (e: Exception) {
                            Log.e("VoiceController", "MediaPlayer error: ${e.message}")
                            file.delete()
                            fallbackAndroidTts(clean)
                        }
                    }
                    return@execute
                } catch (e: Exception) {
                    Log.e("VoiceController", "audio file error: ${e.message}")
                }
            }
            fallbackAndroidTts(clean)
        }
    }

    private fun fallbackAndroidTts(text: String) {
        mainHandler.post {
            runCatching {
                tts?.language = Locale.forLanguageTag("en-IN")
                tts?.setPitch(1.05f)
                tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "sia_tts")
            }
        }
    }

    private fun stopSpeakingInternal() {
        mainHandler.post {
            runCatching {
                mediaPlayer?.let { mp ->
                    if (mp.isPlaying) mp.stop()
                    safeRelease(mp)
                }
            }
            mediaPlayer = null
            runCatching { tts?.stop() }
        }
    }

    private fun safeRelease(mp: MediaPlayer) {
        runCatching { mp.release() }
    }

    private fun sanitizeForSpeech(text: String): String {
        var s = text
        // Remove code blocks / markdown noise for natural speech
        s = s.replace(Regex("```[\\s\\S]*?```"), " code block ")
        s = s.replace(Regex("`([^`]*)`"), "$1")
        s = s.replace(Regex("\\[([^\\]]*)\\]\\([^)]*\\)"), "$1")
        s = s.replace(Regex("[#*_>~|]"), " ")
        s = s.replace(Regex("\\s+"), " ")
        return s.trim()
    }

    fun stop() {
        stopSpeakingInternal()
        mainHandler.post { onTtsEnd?.invoke() }
    }

    fun isSpeaking(): Boolean {
        val mp = mediaPlayer
        val playing = try { mp?.isPlaying ?: false } catch (e: Exception) { false }
        return playing || (tts?.isSpeaking ?: false)
    }

    fun shutdown() {
        stopSpeakingInternal()
        executor.execute {
            runCatching { recognizer?.destroy() }
            runCatching { tts?.shutdown() }
            recognizer = null
            tts = null
        }
        executor.shutdown()
    }

    private fun mapSpeechError(error: Int): String? = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Please try again."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected."
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Network error during voice input."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
        SpeechRecognizer.ERROR_CLIENT -> null
        else -> "Voice input error. Please try again."
    }

    companion object {
        const val DEFAULT_VOICE = "en-IN-NeerjaNeural"
    }
}
