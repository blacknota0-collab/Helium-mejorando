package com.example.ui.screens.media

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

enum class NeriSourceFilter(val label: String) {
    ALL("Todo"),
    LOCAL("App local"),
    TELEDRIVE("TeleDrive"),
    FAVORITES("Favoritos"),
}

enum class NeriRepeatMode(val label: String) {
    OFF("Sin repetir"),
    ALL("Repetir lista"),
    ONE("Repetir una"),
}

data class NeriTrack(
    val id: String,
    val title: String,
    val artist: String,
    val fileName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val dateMs: Long,
    val localPath: String,
    val isCloud: Boolean,
    val isDownloaded: Boolean,
    val fileId: Int = 0,
    val chatId: Long = 0L,
    val originLabel: String = "",
    val coverPath: String = "",
)

data class NeriPlaylist(
    val id: String,
    val name: String,
    val trackIds: List<String>,
)

data class LyricLine(
    val timeMs: Long,
    val text: String,
)

object NeriPlayerPrefs {
    private const val PREFS_NAME = "chatlocal_neriplayer"
    private const val KEY_FAVS = "favorite_track_ids"
    private const val KEY_PLAYLISTS = "playlists_json"
    private const val KEY_SPEED = "playback_speed"

    private val lrcRegex = Regex("^\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?](.*)$")

    fun loadFavorites(context: Context): Set<String> =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_FAVS, emptySet())
            ?.toSet()
            .orEmpty()

    fun toggleFavorite(context: Context, trackId: String): Set<String> {
        val next = loadFavorites(context).toMutableSet()
        if (!next.add(trackId)) next.remove(trackId)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit { putStringSet(KEY_FAVS, next) }
        return next
    }

    fun loadSpeed(context: Context): Float =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_SPEED, 1f)
            .coerceIn(0.5f, 2f)

    fun saveSpeed(context: Context, speed: Float) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit { putFloat(KEY_SPEED, speed.coerceIn(0.5f, 2f)) }
    }

    fun loadPlaylists(context: Context): List<NeriPlaylist> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PLAYLISTS, "[]").orEmpty()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val idsArr = obj.optJSONArray("tracks") ?: JSONArray()
                val ids = (0 until idsArr.length()).mapNotNull { j -> idsArr.optString(j).takeIf { it.isNotBlank() } }
                NeriPlaylist(
                    id = obj.optString("id"),
                    name = obj.optString("name"),
                    trackIds = ids,
                ).takeIf { it.id.isNotBlank() && it.name.isNotBlank() }
            }
        }.getOrDefault(emptyList())
    }

    fun savePlaylists(context: Context, list: List<NeriPlaylist>) {
        val arr = JSONArray()
        list.take(40).forEach { pl ->
            arr.put(
                JSONObject()
                    .put("id", pl.id)
                    .put("name", pl.name)
                    .put("tracks", JSONArray(pl.trackIds)),
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit { putString(KEY_PLAYLISTS, arr.toString()) }
    }

    /** Splits common `"Artist - Title.mp3"` filenames cleanly for NeriPlayer display. */
    fun parseArtistAndTitle(fileName: String, fallbackArtist: String): Pair<String, String> {
        val base = fileName.substringBeforeLast('.').replace('_', ' ').trim()
        val sepIdx = base.indexOf(" - ")
        return if (sepIdx in 2..48) {
            val left = base.substring(0, sepIdx).trim()
            val right = base.substring(sepIdx + 3).trim()
            if (right.isNotBlank()) left to right else fallbackArtist to base
        } else {
            fallbackArtist to base.ifBlank { fileName }
        }
    }

    /** Parses standard LRC timestamps into sorted lyric cues safely without catastrophic backtracking. */
    fun parseLrc(raw: String): List<LyricLine> {
        if (raw.isBlank()) return emptyList()
        return raw.lineSequence()
            .take(500)
            .mapNotNull { line ->
                val m = lrcRegex.matchEntire(line.trim()) ?: return@mapNotNull null
                val min = m.groupValues[1].toLongOrNull() ?: return@mapNotNull null
                val sec = m.groupValues[2].toLongOrNull() ?: return@mapNotNull null
                val fracRaw = m.groupValues[3]
                val fracMs = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val text = m.groupValues[4].trim()
                if (text.isBlank()) null else LyricLine(min * 60_000L + sec * 1_000L + fracMs, text)
            }
            .sortedBy { it.timeMs }
            .toList()
    }

    fun formatDuration(ms: Long): String {
        val totalSec = (ms.coerceAtLeast(0L) / 1000L)
        val min = totalSec / 60L
        val sec = totalSec % 60L
        return String.format(Locale.ROOT, "%d:%02d", min, sec)
    }
}
