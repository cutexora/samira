package com.samira.assistant.service.voice

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class VoiceController(private val context: Context) {

    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    var onTranscript: ((String) -> Unit)? = null
    var onListeningChange: ((Boolean) -> Unit)? = null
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
                    Log.e("VoiceController", "Speech error: $error")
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
                override fun onPartialResults(partial: android.os.Bundle?) {}
                override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
            })
        }
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.forLanguageTag("en-IN")
                tts?.setPitch(1.0f)
                tts?.setSpeechRate(1.0f)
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

    fun speak(text: String) {
        executor.execute {
            runCatching {
                tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "samira_tts")
            }
            mainHandler.post { onTtsStart?.invoke() }
        }
    }

    fun stop() {
        executor.execute {
            runCatching { tts?.stop() }
            mainHandler.post { onTtsEnd?.invoke() }
        }
    }

    fun isSpeaking(): Boolean {
        return tts?.isSpeaking ?: false
    }

    fun shutdown() {
        executor.execute {
            runCatching { recognizer?.destroy() }
            runCatching { tts?.shutdown() }
            recognizer = null
            tts = null
        }
        executor.shutdown()
    }
}
