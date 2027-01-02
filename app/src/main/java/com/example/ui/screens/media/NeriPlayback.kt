package com.example.ui.screens.media

import android.content.Context
import android.media.audiofx.Equalizer
import androidx.compose.runtime.mutableStateOf
import androidx.media3.common.AudioAttributes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Reproductor único de NeriPlayer para todo el proceso, así la música sigue al
 * salir de la pantalla. No es un servicio en primer plano: en segundo plano
 * Android puede cortarlo. Usar solo desde el hilo principal.
 */
object NeriPlayback {
    val track = mutableStateOf<NeriTrack?>(null)
    val isPlaying = mutableStateOf(false)
    val lyrics = mutableStateOf<List<LyricLine>>(emptyList())
    val sleepMinutes = mutableStateOf<Int?>(null)

    private val scope: CoroutineScope by lazy { MainScope() }
    private var sleepJob: Job? = null
    private var exo: ExoPlayer? = null
    private var eq: Equalizer? = null

    fun player(context: Context): ExoPlayer = exo ?: ExoPlayer.Builder(context.applicationContext)
        .build()
        .apply {
            setAudioAttributes(AudioAttributes.DEFAULT, true)
            setHandleAudioBecomingNoisy(true)
            playbackParameters = PlaybackParameters(NeriPlayerPrefs.loadSpeed(context))
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    NeriPlayback.isPlaying.value = playing
                }
            })
        }
        .also { exo = it }

    fun equalizer(): Equalizer? {
        val session = exo?.audioSessionId ?: return null
        if (eq == null && session != 0) {
            eq = runCatching { Equalizer(0, session).apply { enabled = true } }.getOrNull()
        }
        return eq
    }

    fun toggle() {
        exo?.let { if (it.isPlaying) it.pause() else it.play() }
    }

    fun pause() {
        exo?.pause()
    }

    fun startSleepTimer(minutes: Int?) {
        sleepJob?.cancel()
        sleepMinutes.value = minutes
        if (minutes == null) return
        sleepJob = scope.launch(Dispatchers.Main) {
            var left: Int = minutes
            while (left > 0) {
                delay(60_000L)
                left--
                sleepMinutes.value = left
            }
            pause()
            sleepMinutes.value = null
        }
    }

    /** Detiene y libera todo (botón cerrar del mini reproductor). */
    fun stop() {
        startSleepTimer(null)
        runCatching { eq?.release() }
        eq = null
        exo?.release()
        exo = null
        track.value = null
        isPlaying.value = false
        lyrics.value = emptyList()
    }
}
