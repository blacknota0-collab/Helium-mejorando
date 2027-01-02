package com.example.data.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Locale

/**
 * Zero-dependency wrapper around native Android [android.speech.SpeechRecognizer]
 * providing real-time partial and final dictation into the chat composer.
 *
 * OPTIMIZADO: un solo listener reutilizable; se limpia correctamente al destruir.
 */
class SpeechDictationController(
    context: Context,
    private val onPartialResult: (String) -> Unit,
    private val onFinalResult: (String) -> Unit,
    private val onListeningChanged: (Boolean) -> Unit,
    private val onError: (String) -> Unit,
) {
    private val appContext: Context = context.applicationContext
    private var recognizer: android.speech.SpeechRecognizer? = null
    private var isListening = false

    private val recognitionListener = object : android.speech.RecognitionListener {
        override fun onReadyForSpeech(params: android.os.Bundle?) {
            isListening = true
            onListeningChanged(true)
        }
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {
            isListening = false
            onListeningChanged(false)
        }
        override fun onError(error: Int) {
            isListening = false
            onListeningChanged(false)
            if (error != android.speech.SpeechRecognizer.ERROR_NO_MATCH &&
                error != android.speech.SpeechRecognizer.ERROR_CLIENT
            ) {
                val msg = when (error) {
                    android.speech.SpeechRecognizer.ERROR_AUDIO -> "Error de audio del micrófono"
                    android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Falta permiso de micrófono"
                    android.speech.SpeechRecognizer.ERROR_NETWORK,
                    android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Sin conexión para dictado; intenta modo offline"
                    android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No se detectó voz"
                    else -> "No se pudo completar el dictado"
                }
                onError(msg)
            }
        }
        override fun onResults(results: android.os.Bundle?) {
            isListening = false
            onListeningChanged(false)
            val text = results
                ?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (text.isNotEmpty()) onFinalResult(text)
        }
        override fun onPartialResults(partialResults: android.os.Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isNotEmpty()) onPartialResult(partial)
        }
        override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
    }

    fun isOnDeviceAvailable(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            runCatching { android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext) }
                .getOrDefault(false)

    fun isAvailable(): Boolean =
        isOnDeviceAvailable() || android.speech.SpeechRecognizer.isRecognitionAvailable(appContext)

    fun startListening() {
        if (isListening) return
        if (!isAvailable()) {
            onError("Reconocimiento de voz no disponible en este dispositivo")
            return
        }
        runCatching {
            val sr = recognizer ?: run {
                val created = if (
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    runCatching {
                        android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
                    }.getOrDefault(false)
                ) {
                    android.speech.SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
                } else {
                    android.speech.SpeechRecognizer.createSpeechRecognizer(appContext)
                }
                created.also {
                    it.setRecognitionListener(recognitionListener)
                    recognizer = it
                }
            }
            val intent = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                )
                putExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            }
            sr.startListening(intent)
        }.onFailure {
            isListening = false
            onListeningChanged(false)
            onError("No se pudo iniciar el dictado")
        }
    }

    fun stopListening() {
        if (isListening) {
            runCatching { recognizer?.stopListening() }
            isListening = false
            onListeningChanged(false)
        }
    }

    fun destroy() {
        isListening = false
        runCatching {
            recognizer?.cancel()
            recognizer?.destroy()
        }
        recognizer = null
    }
}
