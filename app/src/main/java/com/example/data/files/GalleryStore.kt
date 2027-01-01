package com.example.data.files

import android.content.Context
import java.io.File

data class GallerySettings(
    val columns: Int = 3,
    val groupByDay: Boolean = true,
    val showNames: Boolean = false,
    val confirmDelete: Boolean = true,
    val autoPurge: Boolean = false,
    val slideshowSeconds: Int = 4,
)

/** Favoritos, álbumes y papelera son solo marcas: los archivos no se mueven, así el chat no se rompe. */
class GalleryStore(context: Context) {
    private val appCtx = context.applicationContext
    private val prefs = appCtx.getSharedPreferences("gallery_prefs", Context.MODE_PRIVATE)

    private fun set(key: String): Set<String> = prefs.getStringSet(key, emptySet()).orEmpty().toSet()
    private fun save(key: String, value: Set<String>) = prefs.edit().putStringSet(key, value).apply()

    fun settings() = GallerySettings(
        columns = prefs.getInt("columns", 3).coerceIn(2, 6),
        groupByDay = prefs.getBoolean("groupByDay", true),
        showNames = prefs.getBoolean("showNames", false),
        confirmDelete = prefs.getBoolean("confirmDelete", true),
        autoPurge = prefs.getBoolean("autoPurge", false),
        slideshowSeconds = prefs.getInt("slideshow", 4),
    )

    fun saveSettings(s: GallerySettings) = prefs.edit()
        .putInt("columns", s.columns)
        .putBoolean("groupByDay", s.groupByDay)
        .putBoolean("showNames", s.showNames)
        .putBoolean("confirmDelete", s.confirmDelete)
        .putBoolean("autoPurge", s.autoPurge)
        .putInt("slideshow", s.slideshowSeconds)
        .apply()

    fun favorites(): Set<String> = set("favorites")

    fun toggleFavorites(paths: Set<String>) {
        val current = favorites()
        save("favorites", if (current.containsAll(paths)) current - paths else current + paths)
    }

    /** Ruta -> momento en que se envió a la papelera. */
    fun trash(): Map<String, Long> = set("trash").associate {
        it.substringAfter('|') to (it.substringBefore('|').toLongOrNull() ?: 0L)
    }

    private fun saveTrash(map: Map<String, Long>) = save("trash", map.map { "${it.value}|${it.key}" }.toSet())

    fun moveToTrash(paths: Set<String>) {
        val now = System.currentTimeMillis()
        saveTrash(trash() + paths.associateWith { now })
    }

    fun restore(paths: Set<String>) = saveTrash(trash() - paths)

    fun deleteForever(paths: Set<String>) {
        val root = appCtx.filesDir.canonicalPath + File.separator
        val gone = paths.filter {
            val file = File(it)
            file.canonicalPath.startsWith(root) && (!file.exists() || file.delete())
        }.toSet()
        saveTrash(trash() - gone)
        save("favorites", favorites() - gone)
        albums().forEach { (name, items) -> save("album:$name", items - gone) }
    }

    fun purgeExpired() {
        if (!settings().autoPurge) return
        val limit = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
        val old = trash().filterValues { it < limit }.keys
        if (old.isNotEmpty()) deleteForever(old)
    }

    fun albums(): Map<String, Set<String>> = set("albumNames").sortedBy { it.lowercase() }
        .associateWith { set("album:$it") }

    fun addToAlbum(name: String, paths: Set<String>) {
        val clean = name.trim().take(36)
        if (clean.isEmpty()) return
        save("albumNames", set("albumNames") + clean)
        save("album:$clean", set("album:$clean") + paths)
    }

    fun removeFromAlbum(name: String, paths: Set<String>) = save("album:$name", set("album:$name") - paths)

    fun deleteAlbum(name: String) {
        save("albumNames", set("albumNames") - name)
        prefs.edit().remove("album:$name").apply()
    }
}
