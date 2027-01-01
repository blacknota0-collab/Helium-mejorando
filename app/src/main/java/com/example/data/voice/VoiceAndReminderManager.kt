package com.example.data.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.data.model.TextProcessing
import java.util.Calendar
import java.util.Locale

object ReminderParser {
    // Regex precompiladas: antes se creaban en cada llamada y se llaman en cada pulsación de Enviar.
    private val RX_REMINDER_INTENT = Regex(
        "^\\s*(recuerdame|pon(me)? (una |un )?(alarma|recordatorio)|agenda(me)? )",
    )
    private val RX_RELATIVE = Regex("en (\\d+) (minuto|hora|dia)")
    private val RX_TIME = Regex("a las? (\\d{1,2})(?::(\\d{2}))?( y media)?")
    private val RX_AFTERNOON = Regex("de la (tarde|noche)|\\bp\\.? ?m\\b")
    private val RX_MORNING = Regex("(de|por) la manana")

    private val DAYS = arrayOf("domingo", "lunes", "martes", "miercoles", "jueves", "viernes", "sabado")

    fun isReminderIntent(text: String): Boolean {
        val clean = TextProcessing.stripAccents(text.lowercase())
        return RX_REMINDER_INTENT.containsMatchIn(clean)
    }

    fun parseDateTime(text: String): Calendar {
        val clean = TextProcessing.stripAccents(text.lowercase())
        val cal = Calendar.getInstance().apply { set(Calendar.SECOND, 0) }

        val relative = RX_RELATIVE.find(clean)
        if (relative != null) {
            val field = when (relative.groupValues[2]) {
                "minuto" -> Calendar.MINUTE
                "hora" -> Calendar.HOUR_OF_DAY
                else -> Calendar.DAY_OF_MONTH
            }
            cal.add(field, relative.groupValues[1].toInt().coerceAtMost(10_000))
            return cal
        }

        val timeMatch = RX_TIME.find(clean)
        var hour = timeMatch?.groupValues?.get(1)?.toInt()?.coerceIn(0, 23) ?: 9
        val minute = if (timeMatch?.groupValues?.get(3)?.isNotEmpty() == true) 30
        else timeMatch?.groupValues?.get(2)?.toIntOrNull() ?: 0
        if (hour < 12 && RX_AFTERNOON.containsMatchIn(clean)) hour += 12

        var targetDay = -1
        for (i in DAYS.indices) {
            if (clean.contains(DAYS[i])) { targetDay = i; break }
        }
        val cleanedForMorning = clean.replace(RX_MORNING, "")
        val tomorrow = cleanedForMorning.contains("manana")

        cal.set(Calendar.HOUR_OF_DAY, hour)
        cal.set(Calendar.MINUTE, minute)
        when {
            clean.contains("pasado manana") -> cal.add(Calendar.DAY_OF_MONTH, 2)
            tomorrow -> cal.add(Calendar.DAY_OF_MONTH, 1)
            targetDay >= 0 -> {
                var diff = (targetDay + 1 - cal.get(Calendar.DAY_OF_WEEK) + 7) % 7
                if (diff == 0 && cal.timeInMillis <= System.currentTimeMillis()) diff = 7
                cal.add(Calendar.DAY_OF_MONTH, diff)
            }
            cal.timeInMillis <= System.currentTimeMillis() -> cal.add(Calendar.DAY_OF_MONTH, 1)
        }
        return cal
    }

    fun calendarIntent(title: String, whenCal: Calendar): Intent =
        Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, title)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, whenCal.timeInMillis)

    fun alarmIntent(title: String, whenCal: Calendar): Intent =
        Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, whenCal.get(Calendar.HOUR_OF_DAY))
            .putExtra(AlarmClock.EXTRA_MINUTES, whenCal.get(Calendar.MINUTE))
            .putExtra(AlarmClock.EXTRA_MESSAGE, title)
}

class VoiceController(context: Context) {
    @Volatile
    var isReady: Boolean = false
        private set

    private var currentSpeechRate: Float = 1.0f

    // Listener único reutilizable (antes se creaba un objeto por cada speak())
    private var onFinishedCallback: (() -> Unit)? = null

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {}
        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            val cb = onFinishedCallback
            onFinishedCallback = null
            cb?.invoke()
        }
        override fun onDone(utteranceId: String?) {
            if (utteranceId == "end") {
                val cb = onFinishedCallback
                onFinishedCallback = null
                cb?.invoke()
            }
        }
    }

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        isReady = status == TextToSpeech.SUCCESS
        if (isReady) {
            runCatching {
                val targetLang = Locale.getDefault().language
                val offlineVoice = tts.voices
                    ?.filter { !it.isNetworkConnectionRequired && it.locale.language.equals(targetLang, ignoreCase = true) }
                    ?.maxByOrNull { it.quality }
                if (offlineVoice != null) {
                    tts.voice = offlineVoice
                }
                tts.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                tts.setSpeechRate(currentSpeechRate)
                tts.setOnUtteranceProgressListener(progressListener)
            }
        }
    }

    fun setSpeechRate(rate: Float) {
        currentSpeechRate = rate.coerceIn(0.6f, 2.0f)
        if (isReady) runCatching { tts.setSpeechRate(currentSpeechRate) }
    }

    /**
     * Divide el texto en chunks por párrafos/oraciones.
     * OPTIMIZADO: sin crear una List de 7 ints por chunk; usa un bucle inline.
     */
    private fun splitIntoSpeechChunks(text: String, maxChunkLen: Int = 2600): List<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.length <= maxChunkLen) return listOf(trimmed)

        val chunks = ArrayList<String>(trimmed.length / maxChunkLen + 2)
        var cursor = 0
        val len = trimmed.length
        while (cursor < len) {
            val hardEnd = (cursor + maxChunkLen).coerceAtMost(len)
            if (hardEnd == len) {
                val part = trimmed.substring(cursor).trim()
                if (part.isNotEmpty()) chunks.add(part)
                break
            }
            val window = trimmed.substring(cursor, hardEnd)
            val minBreak = maxChunkLen / 3

            // Buscar el mejor punto de corte sin crear listas
            var best = -1
            // Preferimos \n\n
            var i = window.lastIndexOf("\n\n")
            if (i > minBreak) best = i
            if (best < 0) { i = window.lastIndexOf(". "); if (i > minBreak) best = i }
            if (best < 0) { i = window.lastIndexOf("! "); if (i > minBreak) best = i }
            if (best < 0) { i = window.lastIndexOf("? "); if (i > minBreak) best = i }
            if (best < 0) { i = window.lastIndexOf('\n'); if (i > minBreak) best = i }
            if (best < 0) { i = window.lastIndexOf(", "); if (i > minBreak) best = i }
            if (best < 0) { i = window.lastIndexOf(' '); if (i > minBreak) best = i }

            val end = if (best > 0) cursor + best + 1 else hardEnd
            val part = trimmed.substring(cursor, end).trim()
            if (part.isNotEmpty()) chunks.add(part)
            cursor = end
        }
        return chunks
    }

    fun speak(text: String, onFinished: (() -> Unit)? = null) {
        if (!isReady) {
            onFinished?.invoke()
            return
        }
        val clean = TextProcessing.stripMarkdownForSpeech(text)
        val chunks = splitIntoSpeechChunks(clean)
        if (chunks.isEmpty()) {
            onFinished?.invoke()
            return
        }
        onFinishedCallback = onFinished
        for (i in chunks.indices) {
            val mode = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val id = if (i == chunks.lastIndex) "end" else "part_$i"
            tts.speak(chunks[i], mode, null, id)
        }
    }

    fun stop() {
        if (isReady) tts.stop()
        onFinishedCallback = null
    }

    fun shutdown() {
        onFinishedCallback = null
        runCatching { tts.shutdown() }
    }
}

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
