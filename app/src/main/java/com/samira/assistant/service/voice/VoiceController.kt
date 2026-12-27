package com.samira.assistant.service.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale

class VoiceController(private val context: Context) {

    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady: Boolean = false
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
        mainHandler.post {
            if (recognizer == null && SpeechRecognizer.isRecognitionAvailable(context)) {
                recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {
                            isListening = true
                            onListeningChange?.invoke(true)
                        }

                        override fun onBeginningOfSpeech() {
                            isListening = true
                            onListeningChange?.invoke(true)
                        }

                        override fun onRmsChanged(rmsdB: Float) {}
                        override fun onBufferReceived(buffer: ByteArray?) {}

                        override fun onEndOfSpeech() {
                            isListening = false
                            onListeningChange?.invoke(false)
                        }

                        override fun onError(error: Int) {
                            isListening = false
                            onListeningChange?.invoke(false)
                            val msg = mapSpeechError(error)
                            if (msg != null) onError?.invoke(msg)
                            Log.e("VoiceController", "Speech error: $error ($msg)")
                        }

                        override fun onResults(results: Bundle?) {
                            isListening = false
                            onListeningChange?.invoke(false)
                            val rs = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            val text = rs?.firstOrNull().orEmpty()
                            if (text.isNotBlank()) {
                                onTranscript?.invoke(text)
                            }
                        }

                        override fun onPartialResults(partial: Bundle?) {
                            val rs = partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            val text = rs?.firstOrNull().orEmpty()
                            if (text.isNotBlank()) {
                                onPartialTranscript?.invoke(text)
                            }
                        }

                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                }
            }

            if (tts == null) {
                tts = TextToSpeech(context.applicationContext) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        ttsReady = true
                        tts?.language = Locale.forLanguageTag("en-IN")
                        tts?.setPitch(1.02f)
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
                        ttsReady = false
                        Log.e("VoiceController", "TTS init failed: $status")
                    }
                }
            }
        }
    }

    fun startListening() {
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                onError?.invoke("Speech recognition is not available on this device.")
                return@post
            }
            if (recognizer == null) init()
            val r = recognizer ?: return@post
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            try {
                stop()
                r.startListening(intent)
                isListening = true
                onListeningChange?.invoke(true)
            } catch (e: Exception) {
                isListening = false
                onListeningChange?.invoke(false)
                onError?.invoke("Could not start listening.")
                Log.e("VoiceController", "startListening error", e)
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            runCatching { recognizer?.stopListening() }
            isListening = false
            onListeningChange?.invoke(false)
        }
    }

    fun speak(text: String) {
        if (text.isBlank()) return
        mainHandler.post {
            if (!ttsReady) return@post
            runCatching {
                tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "samira_tts_${System.currentTimeMillis()}")
            }
        }
    }

    fun stop() {
        mainHandler.post {
            runCatching { tts?.stop() }
            onTtsEnd?.invoke()
        }
    }

    fun isSpeaking(): Boolean = tts?.isSpeaking == true

    fun shutdown() {
        mainHandler.post {
            runCatching { recognizer?.destroy() }
            runCatching { tts?.stop() }
            runCatching { tts?.shutdown() }
            recognizer = null
            tts = null
            ttsReady = false
        }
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
}
