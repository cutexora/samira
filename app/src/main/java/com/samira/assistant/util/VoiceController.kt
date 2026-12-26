package com.samira.assistant.util

import android.content.Context
import android.content.Intent
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * On-device voice: Android SpeechRecognizer (mic -> text) + TextToSpeech (text -> audio).
 */
class VoiceController(private val context: Context) {

    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    var onTranscript: ((String) -> Unit)? = null
    var onListeningChange: ((Boolean) -> Unit)? = null

    fun init() {
        if (recognizer != null) return
        recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: android.os.Bundle?) {
                    onListeningChange?.invoke(true)
                }
                override fun onBeginningOfSpeech() { onListeningChange?.invoke(true) }
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { onListeningChange?.invoke(false) }
                override fun onError(error: Int) { onListeningChange?.invoke(false) }
                override fun onResults(results: android.os.Bundle?) {
                    onListeningChange?.invoke(false)
                    val rs = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = rs?.firstOrNull().orEmpty()
                    if (text.isNotBlank()) onTranscript?.invoke(text)
                }
                override fun onPartialResults(partial: android.os.Bundle?) {}
                override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
            })
        }
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.forLanguageTag("en-IN")
            }
        }
    }

    fun startListening() {
        val r = recognizer ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        try {
            r.startListening(intent)
        } catch (e: Exception) {
            onListeningChange?.invoke(false)
        }
    }

    fun stopListening() {
        runCatching { recognizer?.stopListening() }
        onListeningChange?.invoke(false)
    }

    fun speak(text: String) {
        runCatching { tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "samira") }
    }

    fun shutdown() {
        runCatching { recognizer?.destroy() }
        runCatching { tts?.shutdown() }
        recognizer = null
        tts = null
    }
}
