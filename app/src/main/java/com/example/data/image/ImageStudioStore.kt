package com.example.data.image

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persists Image Studio presets, saved seed/character entries, and model profile metadata
 * using atomic JSON writes inside filesDir (automatically included in Chat Local backups).
 *
 * OPTIMIZADO:
 * - Cache en memoria invalidado por (lastModified, length) → evita parsear JSON en cada recomposición.
 * - Invalidación explícita tras save.
 * - Listas con capacidad inicial para reducir reallocs.
 */
class ImageStudioStore(context: Context) {

    private val filesDir: File = context.filesDir
    private val presetsFile: File get() = File(filesDir, "image_presets.json")
    private val seedsFile: File get() = File(filesDir, "image_seeds.json")
    private val profilesFile: File get() = File(filesDir, "image_model_profiles.json")
    private val albumsFile: File get() = File(filesDir, "image_albums.json")
    private val vaultFile: File get() = File(filesDir, "image_vault.json")

    private data class CacheEntry<T>(val stamp: Long, val size: Long, val value: T)

    @Volatile private var presetsCache: CacheEntry<List<ImagePreset>>? = null
    @Volatile private var seedsCache: CacheEntry<List<SavedSeedEntry>>? = null
    @Volatile private var profilesCache: CacheEntry<Map<String, ModelProfileMeta>>? = null
    @Volatile private var albumsCache: CacheEntry<List<ImageAlbum>>? = null
    @Volatile private var vaultCache: CacheEntry<ImageVaultConfig>? = null

    private inline fun <T> loadCached(
        file: File,
        current: CacheEntry<T>?,
        crossinline loader: () -> T,
        crossinline setter: (CacheEntry<T>?) -> Unit,
    ): T {
        val exists = file.exists()
        val stamp = if (exists) file.lastModified() else 0L
        val size = if (exists) file.length() else 0L
        if (current != null && current.stamp == stamp && current.size == size) return current.value
        val loaded = loader()
        setter(CacheEntry(stamp, size, loaded))
        return loaded
    }

    private fun writeAtomically(file: File, content: String) =
        com.example.data.util.AppUtils.writeAtomically(file, content)

    // ---------- Presets ----------
    fun loadPresets(): List<ImagePreset> = loadCached(
        file = presetsFile,
        current = presetsCache,
        loader = { if (!presetsFile.exists()) emptyList() else runCatching { decodePresets(presetsFile.readText()) }.getOrDefault(emptyList()) },
        setter = { presetsCache = it },
    )

    fun savePresets(items: List<ImagePreset>) {
        writeAtomically(presetsFile, encodePresets(items))
        presetsCache = null
    }

    fun encodePresets(items: List<ImagePreset>): String {
        val arr = JSONArray()
        for (p in items) {
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("modelId", p.modelId ?: JSONObject.NULL)
                    .put("prompt", p.prompt)
                    .put("negativePrompt", p.negativePrompt)
                    .put("styles", JSONArray(p.styles.toList()))
                    .put("steps", p.steps)
                    .put("cfg", p.cfg.toDouble())
                    .put("width", p.width)
                    .put("height", p.height)
                    .put("seed", p.seed ?: JSONObject.NULL)
                    .put("createdAt", p.createdAt),
            )
        }
        return arr.toString()
    }

    fun decodePresets(json: String): List<ImagePreset> {
        val arr = JSONArray(json)
        val n = arr.length()
        val out = ArrayList<ImagePreset>(n)
        for (i in 0 until n) {
            val obj = arr.optJSONObject(i) ?: continue
            val stylesArr = obj.optJSONArray("styles")
            val styles: Set<String> = if (stylesArr == null || stylesArr.length() == 0) emptySet() else {
                val s = HashSet<String>(stylesArr.length())
                for (j in 0 until stylesArr.length()) {
                    stylesArr.optString(j).takeIf { it.isNotBlank() }?.let(s::add)
                }
                s
            }
            val seedVal = if (obj.has("seed") && !obj.isNull("seed")) obj.optLong("seed") else null
            val modelVal = if (obj.has("modelId") && !obj.isNull("modelId")) obj.optString("modelId") else null
            out += ImagePreset(
                id = obj.optString("id", "preset_$i"),
                name = obj.optString("name", "Receta"),
                modelId = modelVal?.takeIf { it.isNotBlank() },
                prompt = obj.optString("prompt"),
                negativePrompt = obj.optString("negativePrompt", DEFAULT_IMAGE_NEGATIVE_PROMPT),
                styles = styles,
                steps = obj.optInt("steps", 20).coerceIn(4, 40),
                cfg = obj.optDouble("cfg", 7.5).toFloat().coerceIn(1f, 15f),
                width = obj.optInt("width", 512),
                height = obj.optInt("height", 512),
                seed = seedVal,
                createdAt = obj.optLong("createdAt", 0L),
            )
        }
        out.sortByDescending { it.createdAt }
        return out
    }

    // ---------- Saved Seeds / Characters ----------
    fun loadSavedSeeds(): List<SavedSeedEntry> = loadCached(
        file = seedsFile,
        current = seedsCache,
        loader = { if (!seedsFile.exists()) emptyList() else runCatching { decodeSavedSeeds(seedsFile.readText()) }.getOrDefault(emptyList()) },
        setter = { seedsCache = it },
    )

    fun saveSavedSeeds(items: List<SavedSeedEntry>) {
        writeAtomically(seedsFile, encodeSavedSeeds(items))
        seedsCache = null
    }

    fun encodeSavedSeeds(items: List<SavedSeedEntry>): String {
        val arr = JSONArray()
        for (s in items) {
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("name", s.name)
                    .put("seed", s.seed)
                    .put("modelName", s.modelName)
                    .put("promptSnippet", s.promptSnippet)
                    .put("previewFilePath", s.previewFilePath ?: JSONObject.NULL)
                    .put("createdAt", s.createdAt),
            )
        }
        return arr.toString()
    }

    fun decodeSavedSeeds(json: String): List<SavedSeedEntry> {
        val arr = JSONArray(json)
        val n = arr.length()
        val out = ArrayList<SavedSeedEntry>(n)
        for (i in 0 until n) {
            val obj = arr.optJSONObject(i) ?: continue
            val preview = if (obj.has("previewFilePath") && !obj.isNull("previewFilePath")) {
                obj.optString("previewFilePath").takeIf { it.isNotBlank() }
            } else null
            out += SavedSeedEntry(
                id = obj.optString("id", "seed_$i"),
                name = obj.optString("name", "Semilla"),
                seed = obj.optLong("seed", 0L),
                modelName = obj.optString("modelName"),
                promptSnippet = obj.optString("promptSnippet"),
                previewFilePath = preview,
                createdAt = obj.optLong("createdAt", 0L),
            )
        }
        out.sortByDescending { it.createdAt }
        return out
    }

    // ---------- Model Profiles & Benchmarks ----------
    fun loadModelProfiles(): Map<String, ModelProfileMeta> = loadCached(
        file = profilesFile,
        current = profilesCache,
        loader = { if (!profilesFile.exists()) emptyMap() else runCatching { decodeModelProfiles(profilesFile.readText()) }.getOrDefault(emptyMap()) },
        setter = { profilesCache = it },
    )

    fun saveModelProfiles(profiles: Map<String, ModelProfileMeta>) {
        writeAtomically(profilesFile, encodeModelProfiles(profiles))
        profilesCache = null
    }

    fun encodeModelProfiles(profiles: Map<String, ModelProfileMeta>): String {
        val root = JSONObject()
        for ((id, m) in profiles) {
            root.put(
                id,
                JSONObject()
                    .put("notes", m.notes)
                    .put("recommendedSteps", m.recommendedSteps ?: JSONObject.NULL)
                    .put("recommendedCfg", m.recommendedCfg?.toDouble() ?: JSONObject.NULL)
                    .put("avgSecPerStep", m.avgSecPerStep?.toDouble() ?: JSONObject.NULL)
                    .put("sampleCount", m.sampleCount)
                    .put("lastDurationMs", m.lastDurationMs ?: JSONObject.NULL)
                    .put("previewFilePath", m.previewFilePath ?: JSONObject.NULL),
            )
        }
        return root.toString()
    }

    fun decodeModelProfiles(json: String): Map<String, ModelProfileMeta> {
        val root = JSONObject(json)
        val out = LinkedHashMap<String, ModelProfileMeta>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val id = keys.next()
            val obj = root.optJSONObject(id) ?: continue
            out[id] = ModelProfileMeta(
                modelId = id,
                notes = obj.optString("notes"),
                recommendedSteps = if (obj.has("recommendedSteps") && !obj.isNull("recommendedSteps")) obj.optInt("recommendedSteps") else null,
                recommendedCfg = if (obj.has("recommendedCfg") && !obj.isNull("recommendedCfg")) obj.optDouble("recommendedCfg").toFloat() else null,
                avgSecPerStep = if (obj.has("avgSecPerStep") && !obj.isNull("avgSecPerStep")) obj.optDouble("avgSecPerStep").toFloat() else null,
                sampleCount = obj.optInt("sampleCount", 0),
                lastDurationMs = if (obj.has("lastDurationMs") && !obj.isNull("lastDurationMs")) obj.optLong("lastDurationMs") else null,
                previewFilePath = if (obj.has("previewFilePath") && !obj.isNull("previewFilePath")) obj.optString("previewFilePath").takeIf { it.isNotBlank() } else null,
            )
        }
        return out
    }

    // ---------- Albums ----------
    fun loadAlbums(): List<ImageAlbum> = loadCached(
        file = albumsFile,
        current = albumsCache,
        loader = {
            if (!albumsFile.exists()) emptyList() else runCatching {
                val arr = JSONArray(albumsFile.readText())
                val out = ArrayList<ImageAlbum>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val name = obj.optString("name").trim()
                    if (name.isNotBlank()) {
                        out += ImageAlbum(
                            id = obj.optString("id", "album_$i"),
                            name = name,
                            createdAt = obj.optLong("createdAt", 0L),
                        )
                    }
                }
                out.sortBy { it.name.lowercase() }
                out
            }.getOrDefault(emptyList())
        },
        setter = { albumsCache = it },
    )

    fun saveAlbums(albums: List<ImageAlbum>) {
        val arr = JSONArray()
        for (a in albums) {
            arr.put(JSONObject().put("id", a.id).put("name", a.name).put("createdAt", a.createdAt))
        }
        writeAtomically(albumsFile, arr.toString())
        albumsCache = null
    }

    // ---------- Private Vault Config ----------
    fun loadVaultConfig(): ImageVaultConfig = loadCached(
        file = vaultFile,
        current = vaultCache,
        loader = {
            if (!vaultFile.exists()) ImageVaultConfig() else runCatching {
                val obj = JSONObject(vaultFile.readText())
                ImageVaultConfig(
                    pinHash = if (obj.has("pinHash") && !obj.isNull("pinHash")) obj.optString("pinHash").takeIf { it.isNotBlank() } else null,
                    useDeviceLock = obj.optBoolean("useDeviceLock", true),
                )
            }.getOrDefault(ImageVaultConfig())
        },
        setter = { vaultCache = it },
    )

    fun saveVaultConfig(config: ImageVaultConfig) {
        val obj = JSONObject()
            .put("pinHash", config.pinHash ?: JSONObject.NULL)
            .put("useDeviceLock", config.useDeviceLock)
        writeAtomically(vaultFile, obj.toString())
        vaultCache = null
    }
}