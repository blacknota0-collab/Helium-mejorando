package com.example.data.repository

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.example.data.model.Agent
import com.example.data.model.AppSettings
import com.example.data.model.ArchivedChat
import com.example.data.model.ChatMessage
import com.example.data.model.ContactItem
import com.example.data.model.DocumentInfo
import com.example.data.model.FavoriteItem
import com.example.data.model.Group
import com.example.data.model.ModelMode
import com.example.data.model.ModelSlot
import com.example.data.model.PendingSessionInfo
import com.example.data.model.QuickTemplate
import com.example.data.model.QuizQuestion
import com.example.data.model.SavedQuiz
import com.example.data.model.Skill
import com.example.data.model.StorageStats
import com.example.data.model.StoryEntry
import com.example.data.model.TaskEntry
import com.example.data.model.TextProcessing
import com.example.data.model.UsageStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Thread-safe local persistence layer 100% compatible with Chat Local v6.1 JSON files
 * and backup archives (ChatLocal_*.zip). Uses atomic write-then-rename to prevent corruption.
 *
 * OPTIMIZADO:
 * - messageCache con límite por bytes totales (no por número de chats).
 * - loadContacts lee solo el último mensaje con lectura tail (no parsea el JSON completo).
 * - collectReferencedPhotoNames: escaneo streaming O(1) RAM en bloques de 8 KB.
 * - Cache de métricas y quizzes para evitar re-parseo.
 * - Sin listas intermedias en concatenaciones grandes.
 */
class LocalStoreRepository(private val context: Context) {

    val filesDir: File get() = context.filesDir
    val cacheDir: File get() = context.cacheDir
    val modelFile: File by lazy { File(filesDir, "modelo.litertlm") }
    val fastModelFile: File by lazy {
        val dedicated = File(filesDir, ModelSlot.FAST.fileName)
        if (!dedicated.exists() && modelFile.exists()) modelFile else dedicated
    }
    val proModelFile: File by lazy { File(filesDir, ModelSlot.PRO.fileName) }

    fun fileForModelSlot(slot: ModelSlot): File = when (slot) {
        ModelSlot.FAST -> fastModelFile
        ModelSlot.PRO -> proModelFile
    }

    val chatsDir: File by lazy { File(filesDir, "chats").apply { mkdirs() } }
    val archiveDir: File by lazy { File(filesDir, "archivados").apply { mkdirs() } }
    val docsDir: File by lazy { File(filesDir, "docs").apply { mkdirs() } }
    val photosDir: File by lazy { File(filesDir, "fotos").apply { mkdirs() } }
    val storiesDir: File by lazy { File(filesDir, "historias").apply { mkdirs() } }
    val conceptMapsDir: File by lazy { File(filesDir, "mapas").apply { mkdirs() } }

    val backupFolders = listOf("chats", "archivados", "docs", "fotos", "historias", "mapas", "generated_images")
    val backupSingleFiles = listOf(
        "agentes.json", "grupos.json", "skills.json", "tareas.json", "archivados.json",
        "docs_agentes.json", "carpetas.json", "resumenes.json", "favoritos.json",
        "fijados.json", "estudio.json", "plantillas.json", "errores.json",
        "etiquetas.json", "guardados.json", "notas.json", "horapico.json",
        "image_presets.json", "image_seeds.json", "image_model_profiles.json",
        "image_albums.json", "image_vault.json", "gen_metrics.json",
        com.example.data.repository.stores.AgentCatalogStore.FILE_NAME,
    )

    val agentCatalogStore by lazy {
        com.example.data.repository.stores.AgentCatalogStore(filesDir)
    }

    private val prefs: SharedPreferences =
        context.getSharedPreferences("MainActivity", Context.MODE_PRIVATE)

    private val fAgents get() = File(filesDir, "agentes.json")
    private val fGroups get() = File(filesDir, "grupos.json")
    private val fSkills get() = File(filesDir, "skills.json")
    private val fTasks get() = File(filesDir, "tareas.json")
    private val fArchiveIndex get() = File(filesDir, "archivados.json")
    private val fDocOwners get() = File(filesDir, "docs_agentes.json")
    private val fFolders get() = File(filesDir, "carpetas.json")
    private val fSummaries get() = File(filesDir, "resumenes.json")
    private val fFavorites get() = File(filesDir, "favoritos.json")
    private val fPinned get() = File(filesDir, "fijados.json")
    private val fStudy get() = File(filesDir, "estudio.json")
    private val fTemplates get() = File(filesDir, "plantillas.json")
    private val fMistakes get() = File(filesDir, "errores.json")
    private val fTags get() = File(filesDir, "etiquetas.json")
    private val fSavedQuizzes get() = File(filesDir, "guardados.json")
    private val fNotes get() = File(filesDir, "notas.json")
    private val fRushHour get() = File(filesDir, "horapico.json")
    private val fMetrics get() = File(filesDir, "gen_metrics.json")
    val fBackupLog get() = File(filesDir, "registro.txt")

    // Orden estricto de bloqueo para evitar deadlocks: metadataLock -> messageCache.
    // writeAtomically nunca adquiere metadataLock.
    private val metadataLock = Any()
    private val metricsLock = Any()

    // ---------- Safe atomic file helpers ----------
    private fun writeAtomically(file: File, content: String) {
        com.example.data.util.AppUtils.writeAtomically(file, content)
        evictMessageCache(file)
    }

    private fun evictMessageCache(file: File) {
        synchronized(messageCache) {
            messageCache.remove(file.path)?.let { removed ->
                totalCacheBytes = (totalCacheBytes - removed.estBytes).coerceAtLeast(0L)
            }
        }
    }

    private fun shortSha256Hex(input: String, hexChars: Int): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        val hex = "0123456789abcdef"
        val sb = StringBuilder(hexChars)
        for (b in digest) {
            sb.append(hex[(b.toInt() ushr 4) and 0xF])
            if (sb.length >= hexChars) break
            sb.append(hex[b.toInt() and 0xF])
            if (sb.length >= hexChars) break
        }
        return sb.toString()
    }

    private class CachedMessages(val stamp: Long, val size: Long, val messages: List<ChatMessage>, val estBytes: Int)

    // Límite por número de chats Y por bytes totales.
    private val messageCache = object : LinkedHashMap<String, CachedMessages>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedMessages>?) = false // gestionamos manual
    }
    private var totalCacheBytes: Long = 0L

    private fun trimMessageCache() {
        synchronized(messageCache) {
            val maxEntries = 3
            val maxBytes = 2L * 1024 * 1024 // 2 MB
            // Evict LRU hasta cumplir ambos límites
            val it = messageCache.entries.iterator()
            while (messageCache.size > maxEntries || totalCacheBytes > maxBytes) {
                if (!it.hasNext()) break
                val e = it.next()
                totalCacheBytes = (totalCacheBytes - e.value.estBytes).coerceAtLeast(0L)
                it.remove()
            }
        }
    }

    private fun readJsonArray(file: File): JSONArray =
        runCatching { if (file.exists()) JSONArray(file.readText()) else JSONArray() }
            .getOrElse { JSONArray() }

    private fun readJsonObject(file: File): JSONObject =
        runCatching { if (file.exists()) JSONObject(file.readText()) else JSONObject() }
            .getOrElse { JSONObject() }

    private fun JSONArray.toObjectList(): List<JSONObject> {
        val n = length()
        val out = ArrayList<JSONObject>(n)
        for (i in 0 until n) {
            val o = optJSONObject(i) ?: continue
            out.add(o)
        }
        return out
    }

    private fun JSONArray.toStringList(): List<String> {
        val n = length()
        val out = ArrayList<String>(n)
        for (i in 0 until n) {
            val s = optString(i, null) ?: continue
            out.add(s)
        }
        return out
    }

    // ---------- Settings ----------
    fun loadSettings(): AppSettings {
        val legacyTheme = if (prefs.contains("claro")) {
            if (prefs.getBoolean("claro", false)) 1 else 2
        } else 0
        val factsRaw = prefs.getString("memory_facts", null)
        val facts: List<String> = if (!factsRaw.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(factsRaw)
                val out = ArrayList<String>(arr.length())
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i)
                    if (s.isNotBlank()) out.add(s)
                }
                out
            }.getOrDefault(emptyList())
        } else emptyList()

        return AppSettings(
            aboutUser = prefs.getString("sobre", "") ?: "",
            briefReplies = prefs.getBoolean("breve", false),
            autoFreeMemory = prefs.getBoolean("liberar", true),
            idleReleaseMinutes = prefs.getInt("idle_release_min", 5).coerceIn(2, 30),
            autoPowerSaver = prefs.getBoolean("ahorro", true),
            themeMode = prefs.getInt("tema", legacyTheme),
            fontScale = prefs.getFloat("letra", 1f),
            compactMode = prefs.getBoolean("compacto", false),
            largeButtons = prefs.getBoolean("grandes", false),
            accentIndex = prefs.getInt("color", 0).coerceIn(0, 4),
            splitPaneMode = prefs.getInt("lado", 0).coerceIn(0, 2),
            backupFolderUri = prefs.getString("carpeta", null),
            lastBackupSignature = prefs.getString("firma", null),
            smartRouting = prefs.getBoolean("smart_routing", true),
            proContextTokens = prefs.getInt("pro_ctx_tokens", 16384),
            fastContextTokens = prefs.getInt("fast_ctx_tokens", 4096),
            proMinFreeRamMb = prefs.getInt("pro_min_ram_mb", 2200),
            fastModelDisplayName = prefs.getString("fast_model_name", "") ?: "",
            proModelDisplayName = prefs.getString("pro_model_name", "") ?: "",
            thermalPauseTempC = prefs.getFloat("thermal_pause_c", 41.0f).coerceIn(38f, 45f),
            ttsSpeed = prefs.getFloat("tts_speed", 1.0f).coerceIn(0.6f, 2.0f),
            ocrFullPdf = prefs.getBoolean("ocr_full_pdf", false),
            memoryFacts = facts,
        )
    }

    fun updateSettings(settings: AppSettings) {
        prefs.edit {
            putString("sobre", settings.aboutUser.take(500))
            putBoolean("breve", settings.briefReplies)
            putBoolean("liberar", settings.autoFreeMemory)
            putInt("idle_release_min", settings.idleReleaseMinutes.coerceIn(2, 30))
            putBoolean("ahorro", settings.autoPowerSaver)
            putInt("tema", settings.themeMode)
            putFloat("letra", settings.fontScale)
            putBoolean("compacto", settings.compactMode)
            putBoolean("grandes", settings.largeButtons)
            putInt("color", settings.accentIndex)
            putInt("lado", settings.splitPaneMode)
            putBoolean("smart_routing", settings.smartRouting)
            putInt("pro_ctx_tokens", settings.proContextTokens)
            putInt("fast_ctx_tokens", settings.fastContextTokens)
            putInt("pro_min_ram_mb", settings.proMinFreeRamMb)
            putString("fast_model_name", settings.fastModelDisplayName)
            putString("pro_model_name", settings.proModelDisplayName)
            putFloat("thermal_pause_c", settings.thermalPauseTempC.coerceIn(38f, 45f))
            putFloat("tts_speed", settings.ttsSpeed.coerceIn(0.6f, 2.0f))
            putBoolean("ocr_full_pdf", settings.ocrFullPdf)
            putString("memory_facts", JSONArray(settings.memoryFacts.take(40)).toString())
            if (settings.backupFolderUri != null) putString("carpeta", settings.backupFolderUri)
            if (settings.lastBackupSignature != null) putString("firma", settings.lastBackupSignature)
            else remove("firma")
        }
    }

    fun getChatModelMode(chatFile: File): ModelMode? {
        val raw = prefs.getString("model_mode_${chatFile.name}", null) ?: return null
        return runCatching { ModelMode.valueOf(raw) }.getOrNull()
    }

    fun setChatModelMode(chatFile: File, mode: ModelMode) {
        prefs.edit { putString("model_mode_${chatFile.name}", mode.name) }
    }

    fun setBackupFolder(uri: String) {
        prefs.edit { putString("carpeta", uri).remove("firma") }
    }

    fun setBackupSignature(signature: String) {
        prefs.edit { putString("firma", signature) }
    }

    fun getDraft(chatFile: File): String = prefs.getString("borrador_${chatFile.name}", "") ?: ""
    fun saveDraft(chatFile: File, text: String) {
        prefs.edit { putString("borrador_${chatFile.name}", text) }
    }

    fun getReplyLengthOverride(chatFile: File): Int = prefs.getInt("largo_${chatFile.name}", 0)
    fun setReplyLengthOverride(chatFile: File, mode: Int) {
        prefs.edit { putInt("largo_${chatFile.name}", mode) }
    }

    // ---------- Chat File Naming ----------
    fun chatFileForId(id: String): File {
        // Evita joinToString con lambda por cada byte; mantiene nombres existentes hasta 200 chars hex
        val bytes = id.toByteArray(Charsets.UTF_8)
        val hex = "0123456789abcdef"
        val sb = StringBuilder(200)
        if (bytes.size * 2 <= 200) {
            for (b in bytes) {
                sb.append(hex[(b.toInt() ushr 4) and 0xF])
                sb.append(hex[b.toInt() and 0xF])
            }
        } else {
            for (b in bytes) {
                sb.append(hex[(b.toInt() ushr 4) and 0xF])
                sb.append(hex[b.toInt() and 0xF])
                if (sb.length >= 190) break
            }
            sb.append('_').append(shortSha256Hex(id, 8))
        }
        return File(chatsDir, "c_$sb.json")
    }

    // ---------- Agents ----------
    private fun defaultAgents(): List<Agent> = listOf(
        Agent(
            name = "Investigador",
            instructions = "Analiza la tarea y aporta datos, pasos y dudas. Di claramente lo que no sepas.",
            temperature = 0.5,
            colorIndex = 3,
            avatarEmoji = "🔎",
        ),
        Agent(
            name = "Programador",
            instructions = "Eres un programador experto. Propón soluciones concretas y código claro, bien estructurado.",
            temperature = 0.3,
            colorIndex = 1,
            avatarEmoji = "💻",
        ),
        Agent(
            name = "Revisor",
            instructions = "Revisa lo anterior, corrige errores y entrega la respuesta final clara y accionable.",
            temperature = 0.4,
            colorIndex = 0,
            avatarEmoji = "✅",
        ),
    )

    fun loadAgents(): List<Agent> {
        if (!fAgents.exists()) return defaultAgents()
        val arr = readJsonArray(fAgents)
        val out = ArrayList<Agent>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val modeRaw = obj.optString("mm", ModelMode.AUTO.name)
            val name = obj.optString("n")
            if (name.isBlank()) continue
            out.add(
                Agent(
                    name = name,
                    instructions = obj.optString("i"),
                    temperature = obj.optDouble("temp", 0.7),
                    colorIndex = obj.optInt("col", kotlin.math.abs(name.hashCode()) % 6),
                    avatarEmoji = obj.optString("av", ""),
                    modelMode = runCatching { ModelMode.valueOf(modeRaw) }.getOrDefault(ModelMode.AUTO),
                ),
            )
        }
        return out
    }

    fun saveAgents(agents: List<Agent>) {
        val arr = JSONArray()
        for (a in agents) {
            arr.put(
                JSONObject()
                    .put("n", a.name)
                    .put("i", a.instructions)
                    .put("temp", a.temperature)
                    .put("col", a.colorIndex)
                    .put("av", a.avatarEmoji)
                    .put("mm", a.modelMode.name),
            )
        }
        writeAtomically(fAgents, arr.toString())
    }

    // ---------- Groups ----------
    fun loadGroups(): List<Group> {
        val arr = readJsonArray(fGroups)
        val out = ArrayList<Group>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val name = obj.optString("n")
            if (name.isBlank()) continue
            out.add(Group(name = name, memberNames = obj.optJSONArray("m")?.toStringList().orEmpty()))
        }
        return out
    }

    fun saveGroups(groups: List<Group>) {
        val arr = JSONArray()
        for (g in groups) {
            arr.put(JSONObject().put("n", g.name).put("m", JSONArray(g.memberNames)))
        }
        writeAtomically(fGroups, arr.toString())
    }

    // ---------- Contacts ----------
    /**
     * Lee SOLO el último mensaje del archivo JSON sin parsear todo el archivo.
     * Los chats son un array JSON: [{"t":"...","u":true,...}, ...]
     * Buscamos el último "t":"..." usando un barrido hacia atrás.
     */
    private fun isUnescapedQuote(text: String, quoteIndex: Int): Boolean {
        var backslashes = 0
        var i = quoteIndex - 1
        while (i >= 0 && text[i] == '\\') {
            backslashes++
            i--
        }
        return (backslashes and 1) == 0
    }

    private fun readLastMessagePreview(file: File): String {
        if (!file.exists() || file.length() == 0L) return ""
        return runCatching {
            val len = file.length()
            val marker = "\"t\":\""
            val windows = longArrayOf(8_192L, 32_768L, 131_072L)
            java.io.RandomAccessFile(file, "r").use { raf ->
                for (window in windows) {
                    val readSize = minOf(len, window).toInt()
                    val buf = ByteArray(readSize)
                    raf.seek(len - readSize)
                    raf.readFully(buf)
                    val tail = String(buf, Charsets.UTF_8)
                    var searchFrom = tail.length
                    while (searchFrom >= marker.length) {
                        val idx = tail.lastIndexOf(marker, searchFrom - 1)
                        if (idx < 0) break
                        if (isUnescapedQuote(tail, idx)) {
                            val sb = StringBuilder(minOf(128, tail.length - (idx + marker.length)))
                            var i = idx + marker.length
                            while (i < tail.length && sb.length < 120) {
                                val c = tail[i]
                                if (c == '\\' && i + 1 < tail.length) {
                                    when (val n = tail[i + 1]) {
                                        'n', 't', 'r' -> sb.append(' ')
                                        'b', 'f' -> {}
                                        '"' -> sb.append('"')
                                        '\\' -> sb.append('\\')
                                        '/' -> sb.append('/')
                                        'u' -> {
                                            if (i + 5 < tail.length) {
                                                val code = tail.substring(i + 2, i + 6).toIntOrNull(16)
                                                if (code != null) sb.append(code.toChar())
                                                i += 6
                                                continue
                                            }
                                        }
                                        else -> sb.append(n)
                                    }
                                    i += 2
                                    continue
                                }
                                if (c == '"') break
                                sb.append(if (c == '\n' || c == '\r') ' ' else c)
                                i++
                            }
                            return@runCatching sb.toString().trim().take(120)
                        }
                        searchFrom = idx
                    }
                    if (readSize.toLong() >= len) break
                }
                ""
            }
        }.getOrDefault("")
    }

    fun loadContacts(): List<ContactItem> {
        val agents = loadAgents()
        val pinnedSet = readJsonArray(fPinned).toStringList().toHashSet()
        val studySet = readJsonArray(fStudy).toStringList().toHashSet()
        val tagsObj = readJsonObject(fTags)

        fun buildContact(
            name: String,
            file: File,
            members: List<Agent>,
            isGroup: Boolean,
            preloadedPreview: String? = null,
        ): ContactItem {
            val last = if (file.exists() && file.length() > 2L) {
                val preview = preloadedPreview ?: readLastMessagePreview(file)
                if (preview.isNotBlank()) preview
                else if (isGroup) members.joinToString(" → ") { it.name }
                else "Toca para chatear"
            } else if (isGroup) {
                members.joinToString(" → ") { it.name }
            } else {
                "Toca para chatear"
            }
            return ContactItem(
                name = name,
                file = file,
                members = members,
                isGroup = isGroup,
                lastMessage = last,
                lastModified = if (file.exists()) file.lastModified() else 0L,
                isPinned = file.name in pinnedSet,
                tag = tagsObj.optString(file.name, ""),
                isStudyMode = file.name in studySet,
                isArchived = file.parentFile == archiveDir,
            )
        }

        val contacts = ArrayList<ContactItem>(16)
        contacts.add(buildContact("Asistente", chatFileForId("Asistente"), emptyList(), false))
        for (a in agents) {
            contacts.add(buildContact(a.name, chatFileForId("a:${a.name}"), listOf(a), false))
        }
        val groups = loadGroups()
        val agentByName = HashMap<String, Agent>(agents.size * 2)
        for (a in agents) agentByName[a.name] = a
        for (g in groups) {
            val members = ArrayList<Agent>(g.memberNames.size)
            for (mName in g.memberNames) agentByName[mName]?.let { members.add(it) }
            contacts.add(buildContact(g.name, chatFileForId("g:${g.name}"), members, true))
        }
        val legacyFiles = chatsDir.listFiles().orEmpty()
        for (file in legacyFiles) {
            if (!file.isFile || file.name.startsWith("c_") || file.extension != "json") continue
            val preview = readLastMessagePreview(file)
            val title = preview.take(30).ifBlank { "Chat anterior" }
            contacts.add(buildContact(title, file, emptyList(), false, preloadedPreview = preview))
        }

        contacts.sortWith(
            compareByDescending<ContactItem> { it.isPinned }.thenByDescending { it.lastModified },
        )
        return contacts
    }

    fun togglePinned(file: File) = toggleStringInArray(fPinned, file.name)
    fun toggleStudyMode(file: File) = toggleStringInArray(fStudy, file.name)

    fun getStudyDocs(file: File): Set<String> =
        prefs.getStringSet("study_docs_${file.name}", emptySet()).orEmpty().toSet()

    fun getStudyMix(file: File): Boolean = prefs.getBoolean("study_mix_${file.name}", false)

    fun getStudyFrom(file: File): Int = prefs.getInt("study_from_${file.name}", 0)

    fun getStudyTo(file: File): Int = prefs.getInt("study_to_${file.name}", 0)

    fun setStudySelection(file: File, docs: Set<String>, mix: Boolean, fromPage: Int, toPage: Int) {
        prefs.edit {
            putStringSet("study_docs_${file.name}", docs.toSet())
            putBoolean("study_mix_${file.name}", mix)
            putInt("study_from_${file.name}", fromPage)
            putInt("study_to_${file.name}", toPage)
        }
    }

    fun setTag(file: File, tag: String) = synchronized(metadataLock) {
        val obj = readJsonObject(fTags)
        val clean = tag.trim()
        if (clean.isEmpty()) obj.remove(file.name) else obj.put(file.name, clean)
        writeAtomically(fTags, obj.toString())
    }

    fun forgetContactMetadata(file: File) {
        val name = file.name
        synchronized(metadataLock) {
            val pinned = readJsonArray(fPinned).toStringList()
            if (name in pinned) writeAtomically(fPinned, JSONArray(pinned - name).toString())
            val study = readJsonArray(fStudy).toStringList()
            if (name in study) writeAtomically(fStudy, JSONArray(study - name).toString())
            val tags = readJsonObject(fTags)
            if (tags.has(name)) {
                tags.remove(name)
                writeAtomically(fTags, tags.toString())
            }
        }
        prefs.edit {
            remove("largo_$name")
            remove("borrador_$name")
            remove("model_mode_$name")
            remove("pin_note_$name")
            remove("study_docs_$name")
            remove("study_mix_$name")
            remove("study_from_$name")
            remove("study_to_$name")
        }
    }

    private fun toggleStringInArray(file: File, value: String) = synchronized(metadataLock) {
        val list = readJsonArray(file).toStringList()
        val updated = if (value in list) list - value else list + value
        writeAtomically(file, JSONArray(updated).toString())
    }

    // ---------- Messages ----------
    fun loadMessages(chatFile: File): List<ChatMessage> {
        val stamp = chatFile.lastModified()
        val length = chatFile.length()
        synchronized(messageCache) {
            val cached = messageCache[chatFile.path]
            if (cached != null && cached.stamp == stamp && cached.size == length) return cached.messages
        }
        val messages = parseMessages(chatFile)
        val est = messages.sumOf { it.text.length + 64 }
        synchronized(messageCache) {
            messageCache.remove(chatFile.path)?.let { removed ->
                totalCacheBytes = (totalCacheBytes - removed.estBytes).coerceAtLeast(0L)
            }
            messageCache[chatFile.path] = CachedMessages(stamp, length, messages, est)
            totalCacheBytes += est
        }
        trimMessageCache()
        return messages
    }

    private fun parseMessages(chatFile: File): List<ChatMessage> {
        val arr = readJsonArray(chatFile)
        val n = arr.length()
        val out = ArrayList<ChatMessage>(n)
        for (idx in 0 until n) {
            val obj = arr.optJSONObject(idx) ?: continue
            val ts = obj.optLong("h", 0L)
            out.add(
                ChatMessage(
                    id = "${chatFile.name}_${idx}_$ts",
                    text = obj.optString("t"),
                    isUser = obj.optBoolean("u", false),
                    author = obj.optString("a", "IA"),
                    timestamp = ts,
                    imageFileName = obj.optString("img", ""),
                    modelTag = obj.optString("mtag", ""),
                    tokensPerSec = obj.optDouble("tps", 0.0).toFloat(),
                ),
            )
        }
        return out
    }

    fun appendMessage(
        chatFile: File,
        text: String,
        isUser: Boolean,
        author: String = "IA",
        imageFileName: String = "",
        modelTag: String = "",
        tokensPerSec: Float = 0f,
    ): List<ChatMessage> {
        val arr = readJsonArray(chatFile)
        arr.put(
            JSONObject()
                .put("t", text)
                .put("u", isUser)
                .put("a", author)
                .put("h", System.currentTimeMillis())
                .put("img", imageFileName)
                .put("mtag", modelTag)
                .put("tps", tokensPerSec.toDouble()),
        )
        writeAtomically(chatFile, arr.toString())
        return loadMessages(chatFile)
    }

    fun replaceMessages(chatFile: File, messages: List<ChatMessage>) {
        val arr = JSONArray()
        for (m in messages) {
            arr.put(
                JSONObject()
                    .put("t", m.text)
                    .put("u", m.isUser)
                    .put("a", m.author)
                    .put("h", m.timestamp)
                    .put("img", m.imageFileName)
                    .put("mtag", m.modelTag)
                    .put("tps", m.tokensPerSec.toDouble()),
            )
        }
        writeAtomically(chatFile, arr.toString())
        clearSummary(chatFile)
    }

    fun deleteMessages(chatFile: File) {
        chatFile.delete()
        evictMessageCache(chatFile)
        clearSummary(chatFile)
    }

    // ---------- Conversation Summaries ----------
    fun getSummary(chatFile: File, firstMsgSignature: String, oldCount: Int): Pair<String, Int>? {
        val obj = readJsonObject(fSummaries).optJSONObject(chatFile.name) ?: return null
        if (obj.optString("m") != firstMsgSignature || obj.optInt("n") > oldCount) return null
        return obj.optString("t", "") to obj.optInt("n", 0)
    }

    fun saveSummary(chatFile: File, summary: String, coveredCount: Int, firstMsgSignature: String) =
        synchronized(metadataLock) {
            val obj = readJsonObject(fSummaries)
            obj.put(
                chatFile.name,
                JSONObject().put("t", summary).put("n", coveredCount).put("m", firstMsgSignature),
            )
            writeAtomically(fSummaries, obj.toString())
        }

    private fun clearSummary(chatFile: File) = synchronized(metadataLock) {
        if (!fSummaries.exists()) return@synchronized
        val obj = readJsonObject(fSummaries)
        if (obj.remove(chatFile.name) != null) {
            writeAtomically(fSummaries, obj.toString())
        }
    }

    // ---------- Archived Chats ----------
    fun loadArchivedChats(): List<ArchivedChat> {
        val arr = readJsonArray(fArchiveIndex)
        val n = arr.length()
        val out = ArrayList<ArchivedChat>(n)
        for (i in 0 until n) {
            val obj = arr.optJSONObject(i) ?: continue
            out.add(
                ArchivedChat(
                    fileName = obj.optString("f"),
                    contactName = obj.optString("c"),
                    isGroup = obj.optBoolean("g", false),
                    title = obj.optString("t", "Sin título"),
                ),
            )
        }
        return out
    }

    fun archiveChat(contact: ContactItem, title: String) = synchronized(metadataLock) {
        val msgs = readJsonArray(contact.file)
        if (msgs.length() == 0 || contact.isArchived) return@synchronized
        val archivedFile = File(archiveDir, "${System.currentTimeMillis()}.json")
        writeAtomically(archivedFile, msgs.toString())
        val index = readJsonArray(fArchiveIndex).put(
            JSONObject()
                .put("f", archivedFile.name)
                .put("c", contact.name)
                .put("g", contact.isGroup)
                .put("t", title.ifBlank { "Sin título" }),
        )
        writeAtomically(fArchiveIndex, index.toString())
        deleteMessages(contact.file)
    }

    fun deleteArchivedChat(archived: ArchivedChat) = synchronized(metadataLock) {
        File(archiveDir, archived.fileName).delete()
        val updated = loadArchivedChats().filterNot { it.fileName == archived.fileName }
        val arr = JSONArray()
        for (a in updated) {
            arr.put(JSONObject().put("f", a.fileName).put("c", a.contactName).put("g", a.isGroup).put("t", a.title))
        }
        writeAtomically(fArchiveIndex, arr.toString())
    }

    // ---------- Skills ----------
    fun loadSkills(): List<Skill> {
        val arr = readJsonArray(fSkills)
        val n = arr.length()
        val out = ArrayList<Skill>(n)
        for (i in 0 until n) {
            val obj = arr.optJSONObject(i) ?: continue
            val name = obj.optString("n")
            if (name.isBlank()) continue
            out.add(Skill(name = name, guide = obj.optString("i")))
        }
        return out
    }

    fun saveSkills(skills: List<Skill>) {
        val arr = JSONArray()
        for (s in skills) arr.put(JSONObject().put("n", s.name).put("i", s.guide))
        writeAtomically(fSkills, arr.toString())
    }

    fun findSimilarSkillIndex(name: String, guide: String): Int {
        val newWords = TextProcessing.extractKeywords("$name $guide")
        val skills = loadSkills()
        if (newWords.isEmpty()) {
            for ((i, existing) in skills.withIndex()) {
                if (existing.name.trim().equals(name.trim(), ignoreCase = true)) return i
            }
            return -1
        }
        for ((i, existing) in skills.withIndex()) {
            if (existing.name.trim().equals(name.trim(), ignoreCase = true)) return i
            val otherWords = TextProcessing.extractKeywords("${existing.name} ${existing.guide}")
            if (otherWords.isEmpty()) continue
            // |intersección| / |unión|
            var inter = 0
            for (w in newWords) if (w in otherWords) inter++
            val union = newWords.size + otherWords.size - inter
            if (union > 0 && inter > 0.4 * union) return i
        }
        return -1
    }

    // ---------- Documents ----------
    fun loadDocuments(): List<DocumentInfo> {
        val owners = readJsonObject(fDocOwners)
        val folders = readJsonObject(fFolders)
        val files = docsDir.listFiles().orEmpty()
        val out = ArrayList<DocumentInfo>(files.size)
        for (file in files) {
            if (!file.isFile) continue
            out.add(
                DocumentInfo(
                    file = file,
                    name = file.name,
                    folder = folders.optString(file.name, ""),
                    ownerAgent = owners.optString(file.name, ""),
                    sizeBytes = file.length(),
                    lastModified = file.lastModified(),
                ),
            )
        }
        out.sortBy { "${it.folder}/${it.name}".lowercase() }
        return out
    }

    fun saveDocument(name: String, content: String): File {
        val cleaned = name.trim().replace(RX_UNSAFE_FILENAME, "_").trim('.').trim()
        val safeName = if (cleaned.isBlank() || cleaned == "." || cleaned == "..") {
            "Documento_${System.currentTimeMillis() / 1000}.txt"
        } else {
            cleaned
        }
        val file = File(docsDir, safeName)
        writeAtomically(file, content)
        return file
    }

    fun setDocumentOwner(file: File, ownerAgent: String) = synchronized(metadataLock) {
        val obj = readJsonObject(fDocOwners)
        if (ownerAgent.isBlank()) obj.remove(file.name) else obj.put(file.name, ownerAgent)
        writeAtomically(fDocOwners, obj.toString())
    }

    fun setDocumentFolder(file: File, folderName: String) = synchronized(metadataLock) {
        val obj = readJsonObject(fFolders)
        val clean = folderName.trim()
        if (clean.isBlank()) obj.remove(file.name) else obj.put(file.name, clean)
        writeAtomically(fFolders, obj.toString())
    }

    fun deleteDocument(file: File) {
        setDocumentOwner(file, "")
        setDocumentFolder(file, "")
        val companionFiguresDir = File(docsDir, "${file.nameWithoutExtension}_figuras")
        if (companionFiguresDir.exists()) companionFiguresDir.deleteRecursively()
        file.delete()
    }

    // ---------- Tasks ----------
    fun loadTasks(): List<TaskEntry> {
        val arr = readJsonArray(fTasks)
        val n = arr.length()
        val out = ArrayList<TaskEntry>(n)
        for (i in 0 until n) {
            val obj = arr.optJSONObject(i) ?: continue
            out.add(
                TaskEntry(
                    index = i,
                    contactName = obj.optString("c"),
                    promptPreview = obj.optString("t"),
                    completedSteps = obj.optInt("p"),
                    totalSteps = obj.optInt("n"),
                ),
            )
        }
        return out
    }

    fun recordTaskProgress(contactName: String, prompt: String, progress: Int, total: Int, isNew: Boolean) =
        synchronized(metadataLock) {
            val list = ArrayList(readJsonArray(fTasks).toObjectList())
            if (!isNew && list.isNotEmpty()) list.removeAt(list.lastIndex)
            list.add(
                JSONObject()
                    .put("c", contactName)
                    .put("t", prompt.take(80))
                    .put("p", progress)
                    .put("n", total),
            )
            val from = if (list.size > 40) list.size - 40 else 0
            writeAtomically(fTasks, JSONArray(list.subList(from, list.size)).toString())
        }

    fun clearCompletedTasks() = synchronized(metadataLock) {
        val remaining = readJsonArray(fTasks).toObjectList().filter { it.optInt("p") != it.optInt("n") }
        writeAtomically(fTasks, JSONArray(remaining).toString())
    }

    fun deleteTaskAt(index: Int) = synchronized(metadataLock) {
        val remaining = readJsonArray(fTasks).toObjectList().filterIndexed { i, _ -> i != index }
        writeAtomically(fTasks, JSONArray(remaining).toString())
    }

    // ---------- Favorites ----------
    fun loadFavorites(): List<FavoriteItem> {
        val arr = readJsonArray(fFavorites)
        val n = arr.length()
        val out = ArrayList<FavoriteItem>(n)
        for (i in 0 until n) {
            val obj = arr.optJSONObject(i) ?: continue
            out.add(
                FavoriteItem(
                    text = obj.optString("t"),
                    contactName = obj.optString("c"),
                    timestamp = obj.optLong("f", 0L),
                    tag = obj.optString("e", ""),
                ),
            )
        }
        return out
    }

    fun saveFavorites(list: List<FavoriteItem>) {
        val arr = JSONArray()
        for (f in list) {
            arr.put(
                JSONObject()
                    .put("t", f.text)
                    .put("c", f.contactName)
                    .put("f", f.timestamp)
                    .put("e", f.tag),
            )
        }
        writeAtomically(fFavorites, arr.toString())
    }

    // ---------- Quick Templates ----------
    private val builtInTemplates = listOf(
        QuickTemplate("Resume", "Resume esto de forma clara:", true),
        QuickTemplate("Corrige", "Corrige la ortografía y mejora la redacción:", true),
        QuickTemplate("Traduce", "Traduce al inglés (si ya está en inglés, al español):", true),
        QuickTemplate("Explícame fácil", "Explícame fácil, paso a paso y con un ejemplo:", true),
        QuickTemplate("Puntos clave", "Extrae los 5 puntos clave en viñetas:", true),
    )

    fun loadTemplates(): List<QuickTemplate> {
        val custom = ArrayList<QuickTemplate>()
        val arr = readJsonArray(fTemplates)
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val name = obj.optString("n")
            if (name.isBlank()) continue
            custom.add(QuickTemplate(name = name, prompt = obj.optString("o"), isBuiltIn = false))
        }
        val out = ArrayList<QuickTemplate>(builtInTemplates.size + custom.size)
        out.addAll(builtInTemplates)
        out.addAll(custom)
        return out
    }

    fun addCustomTemplate(name: String, prompt: String) = synchronized(metadataLock) {
        val arr = readJsonArray(fTemplates)
        arr.put(JSONObject().put("n", name.trim()).put("o", prompt.trim()))
        writeAtomically(fTemplates, arr.toString())
    }

    fun deleteCustomTemplate(name: String) = synchronized(metadataLock) {
        val remaining = readJsonArray(fTemplates).toObjectList().filterNot { it.optString("n") == name }
        writeAtomically(fTemplates, JSONArray(remaining).toString())
    }

    // ---------- Notes ----------
    fun loadNotes(): List<String> = readJsonArray(fNotes).toStringList()
    fun saveNotes(notes: List<String>) = writeAtomically(fNotes, JSONArray(notes).toString())

    // ---------- Quizzes / Mistakes / Rush Hour ----------
    private fun JSONObject.toQuestion(): QuizQuestion {
        val optsArr = optJSONArray("o")
        val opts: List<String> = if (optsArr == null) emptyList() else {
            val n = optsArr.length()
            val out = ArrayList<String>(n)
            for (i in 0 until n) out.add(optsArr.optString(i))
            out
        }
        return QuizQuestion(
            text = optString("q"),
            options = opts,
            correctIndex = optInt("c", 0),
            evidence = optString("e", ""),
        )
    }

    private fun QuizQuestion.toJson(): JSONObject =
        JSONObject()
            .put("q", text)
            .put("o", JSONArray(options))
            .put("c", correctIndex)
            .put("e", evidence)

    fun loadMistakes(): List<QuizQuestion> {
        val arr = readJsonArray(fMistakes)
        val n = arr.length()
        val out = ArrayList<QuizQuestion>(n)
        for (i in 0 until n) {
            val obj = arr.optJSONObject(i) ?: continue
            out.add(obj.toQuestion())
        }
        return out
    }

    fun recordQuizAnswer(question: QuizQuestion, correct: Boolean) = synchronized(metadataLock) {
        val current = loadMistakes()
        val filtered = ArrayList<QuizQuestion>(current.size + 1)
        for (q in current) if (q.text != question.text) filtered.add(q)
        if (!correct) filtered.add(question)
        val arr = JSONArray()
        for (q in filtered) arr.put(q.toJson())
        writeAtomically(fMistakes, arr.toString())
    }

    fun loadSavedQuizzes(): List<SavedQuiz> {
        val arr = readJsonArray(fSavedQuizzes)
        val n = arr.length()
        val out = ArrayList<SavedQuiz>(n)
        for (i in 0 until n) {
            val obj = arr.optJSONObject(i) ?: continue
            val qs = obj.optJSONArray("p")?.toObjectList()?.map { it.toQuestion() }.orEmpty()
            out.add(SavedQuiz(timestamp = obj.optLong("f", 0L), questions = qs))
        }
        return out
    }

    fun saveQuiz(questions: List<QuizQuestion>) = synchronized(metadataLock) {
        val arr = readJsonArray(fSavedQuizzes)
        arr.put(
            JSONObject()
                .put("f", System.currentTimeMillis())
                .put("p", JSONArray(questions.map { it.toJson() })),
        )
        writeAtomically(fSavedQuizzes, arr.toString())
    }

    fun deleteSavedQuiz(index: Int) = synchronized(metadataLock) {
        val remaining = readJsonArray(fSavedQuizzes).toObjectList().filterIndexed { i, _ -> i != index }
        writeAtomically(fSavedQuizzes, JSONArray(remaining).toString())
    }

    fun replaceQuestionGlobally(oldText: String, replacement: QuizQuestion?) = synchronized(metadataLock) {
        fun transform(arr: JSONArray): JSONArray {
            val out = JSONArray()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optString("q") != oldText) out.put(obj)
                else if (replacement != null) out.put(replacement.toJson())
            }
            return out
        }
        if (fMistakes.exists()) writeAtomically(fMistakes, transform(readJsonArray(fMistakes)).toString())
        if (fSavedQuizzes.exists()) {
            val src = readJsonArray(fSavedQuizzes)
            val out = JSONArray()
            for (i in 0 until src.length()) {
                val qObj = src.optJSONObject(i) ?: continue
                val newP = transform(qObj.optJSONArray("p") ?: JSONArray())
                if (newP.length() > 0) {
                    qObj.put("p", newP)
                    out.put(qObj)
                }
            }
            writeAtomically(fSavedQuizzes, out.toString())
        }
        if (fRushHour.exists()) {
            val all = readJsonObject(fRushHour)
            // Snapshot keys para modificar mientras iteramos
            val keys = ArrayList<String>(all.length())
            val kit = all.keys()
            while (kit.hasNext()) keys.add(kit.next())
            for (k in keys) {
                val arr = all.optJSONArray(k) ?: continue
                val newP = transform(arr)
                if (newP.length() == 0) all.remove(k) else all.put(k, newP)
            }
            writeAtomically(fRushHour, all.toString())
        }
    }

    fun loadRushHourQuestions(docName: String): List<QuizQuestion> {
        val arr = readJsonObject(fRushHour).optJSONArray(docName) ?: return emptyList()
        val n = arr.length()
        val out = ArrayList<QuizQuestion>(n)
        for (i in 0 until n) {
            val obj = arr.optJSONObject(i) ?: continue
            out.add(obj.toQuestion())
        }
        return out
    }

    fun saveRushHourQuestions(docName: String, questions: List<QuizQuestion>) = synchronized(metadataLock) {
        val all = readJsonObject(fRushHour)
        all.put(docName, JSONArray(questions.map { it.toJson() }))
        writeAtomically(fRushHour, all.toString())
    }

    // ---------- Resume Sessions ----------
    private fun sessionFile(type: String) = File(filesDir, "sesion_$type.json")

    fun deleteSession(type: String) {
        sessionFile(type).delete()
    }

    fun saveQuizSession(
        questions: List<QuizQuestion>,
        index: Int,
        score: Int,
        saveable: Boolean,
        isRushHour: Boolean,
        elapsedMs: Long,
    ) {
        val type = if (isRushHour) "horapico" else "cuestionario"
        writeAtomically(
            sessionFile(type),
            JSONObject()
                .put("l", JSONArray(questions.map { it.toJson() }))
                .put("n", index)
                .put("p", score)
                .put("g", saveable)
                .put("t", elapsedMs)
                .toString(),
        )
    }

    fun loadQuizSession(isRushHour: Boolean): JSONObject? =
        runCatching {
            val f = sessionFile(if (isRushHour) "horapico" else "cuestionario")
            if (f.exists()) JSONObject(f.readText()) else null
        }.getOrNull()

    fun saveTrainerSession(material: String, completed: List<String>, currentScenario: String) {
        writeAtomically(
            sessionFile("entrenador"),
            JSONObject()
                .put("m", material)
                .put("h", JSONArray(completed))
                .put("s", currentScenario)
                .toString(),
        )
    }

    fun loadTrainerSession(): JSONObject? =
        runCatching {
            val f = sessionFile("entrenador")
            if (f.exists()) JSONObject(f.readText()) else null
        }.getOrNull()

    fun loadPendingSessions(): List<PendingSessionInfo> {
        val list = ArrayList<PendingSessionInfo>(3)
        loadQuizSession(false)?.let { o ->
            val count = o.optJSONArray("l")?.length() ?: 0
            list.add(PendingSessionInfo("cuestionario", "Continuar Cuestionario (${o.optInt("n") + 1}/$count)"))
        }
        loadQuizSession(true)?.let { o ->
            val count = o.optJSONArray("l")?.length() ?: 0
            list.add(PendingSessionInfo("horapico", "Continuar Hora pico (${o.optInt("n") + 1}/$count)"))
        }
        loadTrainerSession()?.let { o ->
            val done = o.optJSONArray("h")?.length() ?: 0
            list.add(PendingSessionInfo("entrenador", "Continuar Entrenador (${done + 1}/4)"))
        }
        return list
    }

    // ---------- Stories ----------
    fun loadStories(): List<StoryEntry> {
        val files = storiesDir.listFiles().orEmpty()
            .filter { it.isFile && it.extension == "txt" }
            .sortedByDescending { it.lastModified() }
        val out = ArrayList<StoryEntry>(files.size)
        for (file in files) {
            val text = runCatching { file.readText() }.getOrDefault("")
            val title = text.lineSequence().firstOrNull().orEmpty().ifBlank { "Historia" }
            out.add(StoryEntry(file = file, title = title, lastModified = file.lastModified(), content = text))
        }
        return out
    }

    fun saveStory(file: File, content: String): StoryEntry {
        writeAtomically(file, content)
        val title = content.lineSequence().firstOrNull().orEmpty().ifBlank { "Historia" }
        return StoryEntry(file = file, title = title, lastModified = file.lastModified(), content = content)
    }

    // ---------- Backup Logs ----------
    fun loadBackupLogs(): List<String> {
        if (!fBackupLog.exists()) return emptyList()
        return fBackupLog.readLines().takeLast(10)
    }

    fun appendBackupLog(entry: String) = synchronized(metadataLock) {
        val existing = if (fBackupLog.exists()) fBackupLog.readLines() else emptyList()
        val sb = StringBuilder()
        val combined = existing + entry
        val from = if (combined.size > 30) combined.size - 30 else 0
        for (i in from until combined.size) {
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append(combined[i])
        }
        writeAtomically(fBackupLog, sb.toString())
    }

    // ---------- Saved Concept Maps ----------
    private val RX_UNSAFE_TITLE = Regex("[^A-Za-z0-9áéíóúÁÉÍÓÚñÑ_-]+")

    fun saveConceptMapPipeFormat(title: String, pipeText: String): File {
        val normalized = title
            .replace(RX_UNSAFE_TITLE, "_")
            .trim('_')
            .ifBlank { "mapa" }
        val safeTitle = if (normalized.length <= 40) {
            normalized
        } else {
            "${normalized.take(33)}_${shortSha256Hex(title.trim(), 6)}"
        }
        val file = File(conceptMapsDir, "$safeTitle.txt")
        writeAtomically(file, pipeText)
        return file
    }

    fun allBackupFiles(): List<File> {
        val out = ArrayList<File>(64)
        for (folderName in backupFolders) {
            val dir = File(filesDir, folderName)
            if (!dir.exists()) continue
            dir.walkTopDown()
                .filter { it.isFile && !it.name.endsWith(".tmp") }
                .forEach { out.add(it) }
        }
        for (name in backupSingleFiles) {
            val f = File(filesDir, name)
            if (f.isFile) out.add(f)
        }
        return out
    }

    // ---------- Low-RAM photo ref scan ----------
    /**
     * Escaneo streaming O(1) RAM con buffer fijo de 8 KB.
     * Tolera JSON compacto o formateado con espacios y no confunde `"img"` dentro de valores de texto.
     */
    private fun collectReferencedPhotoNames(): Set<String> {
        val photoFiles = photosDir.listFiles().orEmpty()
        if (photoFiles.isEmpty()) return emptySet()
        val photoNames = HashSet<String>(photoFiles.size * 2)
        for (f in photoFiles) if (f.isFile) photoNames.add(f.name)

        val used = HashSet<String>(16)
        val scanDirs = arrayOf(chatsDir, archiveDir)
        for (dir in scanDirs) {
            val files = dir.listFiles().orEmpty()
            for (jsonFile in files) {
                if (!jsonFile.isFile || jsonFile.extension != "json") continue
                if (used.size == photoNames.size) return used
                runCatching {
                    jsonFile.bufferedReader(Charsets.UTF_8).use { reader ->
                        scanImgReferences(reader, photoNames, used)
                    }
                }
            }
        }
        return used
    }

    private fun scanImgReferences(
        reader: java.io.Reader,
        photoNames: Set<String>,
        used: MutableSet<String>,
    ) {
        val buf = CharArray(8_192)
        var pos = 0
        var limit = 0
        var pushback = -1

        fun nextChar(): Int {
            if (pushback >= 0) {
                val c = pushback
                pushback = -1
                return c
            }
            if (pos >= limit) {
                limit = reader.read(buf)
                pos = 0
                if (limit <= 0) return -1
            }
            return buf[pos++].code
        }

        val scratch = StringBuilder(64)
        fun readJsonString(maxLen: Int): Boolean {
            scratch.setLength(0)
            var truncated = false
            while (true) {
                val ch = nextChar()
                if (ch < 0) return true
                val c = ch.toChar()
                if (c == '"') return truncated
                if (c == '\\') {
                    val esc = nextChar()
                    if (esc < 0) return true
                    val decoded = when (esc.toChar()) {
                        '"' -> '"'
                        '\\' -> '\\'
                        '/' -> '/'
                        'b' -> '\b'
                        'f' -> '\u000c'
                        'n' -> '\n'
                        'r' -> '\r'
                        't' -> '\t'
                        'u' -> {
                            var code = 0
                            var valid = true
                            for (k in 0 until 4) {
                                val h = nextChar()
                                if (h < 0) return true
                                val digit = Character.digit(h, 16)
                                if (digit < 0) { valid = false; break }
                                code = (code shl 4) or digit
                            }
                            if (valid) code.toChar() else '?'
                        }
                        else -> esc.toChar()
                    }
                    if (!truncated && scratch.length < maxLen) scratch.append(decoded)
                    else truncated = true
                } else {
                    if (!truncated && scratch.length < maxLen) scratch.append(c)
                    else truncated = true
                }
            }
        }

        while (used.size < photoNames.size) {
            val ch = nextChar()
            if (ch < 0) break
            if (ch.toChar() != '"') continue
            val keyTruncated = readJsonString(maxLen = 16)
            if (keyTruncated || scratch.length != 3 ||
                scratch[0] != 'i' || scratch[1] != 'm' || scratch[2] != 'g'
            ) continue
            var sep = nextChar()
            while (sep >= 0 && sep.toChar().isWhitespace()) sep = nextChar()
            if (sep < 0) break
            if (sep.toChar() != ':') {
                pushback = sep
                continue
            }
            var valStart = nextChar()
            while (valStart >= 0 && valStart.toChar().isWhitespace()) valStart = nextChar()
            if (valStart < 0) break
            if (valStart.toChar() != '"') {
                pushback = valStart
                continue
            }
            val valTruncated = readJsonString(maxLen = 512)
            if (!valTruncated && scratch.isNotEmpty()) {
                val img = scratch.toString()
                if (img in photoNames) used.add(img)
            }
        }
    }

    fun deleteUnusedPhotos(names: List<String>) {
        if (names.isEmpty()) return
        val used = collectReferencedPhotoNames()
        for (name in names) if (name !in used) File(photosDir, name).delete()
    }

    // ---------- Pinned Note per Chat ----------
    fun getPinnedNote(chatFile: File): String = prefs.getString("pin_note_${chatFile.name}", "") ?: ""
    fun setPinnedNote(chatFile: File, note: String) {
        val clean = note.trim().take(240)
        prefs.edit {
            if (clean.isEmpty()) remove("pin_note_${chatFile.name}")
            else putString("pin_note_${chatFile.name}", clean)
        }
    }

    // ---------- Generation Metrics (cache en memoria) ----------
    @Volatile
    private var metricsCache: List<com.example.data.model.GenerationMetric>? = null
    @Volatile
    private var metricsCacheStamp: Long = -1L
    @Volatile
    private var metricsCacheSize: Long = -1L

    fun loadGenerationMetrics(): List<com.example.data.model.GenerationMetric> = synchronized(metricsLock) {
        val exists = fMetrics.exists()
        val stamp = if (exists) fMetrics.lastModified() else 0L
        val size = if (exists) fMetrics.length() else 0L
        metricsCache?.let { if (stamp == metricsCacheStamp && size == metricsCacheSize) return it }
        val arr = readJsonArray(fMetrics)
        val n = arr.length()
        val out = ArrayList<com.example.data.model.GenerationMetric>(n)
        for (i in 0 until n) {
            val o = arr.optJSONObject(i) ?: continue
            runCatching {
                out.add(
                    com.example.data.model.GenerationMetric(
                        timestamp = o.optLong("t", 0L),
                        slotLabel = o.optString("s", "E2B"),
                        routingReason = o.optString("r", ""),
                        durationMs = o.optLong("d", 0L),
                        ttftMs = o.optLong("f", 0L),
                        chars = o.optInt("c", 0),
                        approxTokensPerSec = o.optDouble("tps", 0.0).toFloat(),
                    ),
                )
            }
        }
        out.sortByDescending { it.timestamp }
        val snapshot = out.toList()
        metricsCache = snapshot
        metricsCacheStamp = stamp
        metricsCacheSize = size
        snapshot
    }

    fun appendGenerationMetric(metric: com.example.data.model.GenerationMetric) = synchronized(metricsLock) {
        val current = loadGenerationMetrics()
        val updated = ArrayList<com.example.data.model.GenerationMetric>(minOf(current.size + 1, 40))
        updated.add(metric)
        for (m in current) {
            if (updated.size >= 40) break
            updated.add(m)
        }
        val arr = JSONArray()
        for (m in updated) {
            arr.put(
                JSONObject()
                    .put("t", m.timestamp)
                    .put("s", m.slotLabel)
                    .put("r", m.routingReason)
                    .put("d", m.durationMs)
                    .put("f", m.ttftMs)
                    .put("c", m.chars)
                    .put("tps", m.approxTokensPerSec.toDouble()),
            )
        }
        writeAtomically(fMetrics, arr.toString())
        val exists = fMetrics.exists()
        metricsCache = updated.toList()
        metricsCacheStamp = if (exists) fMetrics.lastModified() else 0L
        metricsCacheSize = if (exists) fMetrics.length() else 0L
    }

    // ---------- Document Rename ----------
    private val RX_UNSAFE_FILENAME = Regex("[/\\\\:*?\"<>|]")

    fun renameDocument(doc: DocumentInfo, newName: String): Boolean {
        val clean = newName.trim().replace(RX_UNSAFE_FILENAME, "_")
        if (clean.isBlank()) return false
        val targetName = if (clean.contains('.')) clean else {
            val ext = doc.file.extension
            if (ext.isNotBlank()) "$clean.$ext" else clean
        }
        val dest = File(doc.file.parentFile, targetName)
        if (dest.exists() && dest.absolutePath != doc.file.absolutePath) return false
        val ok = doc.file.renameTo(dest)
        if (ok) synchronized(metadataLock) {
            val owners = readJsonObject(fDocOwners)
            if (owners.has(doc.file.name)) {
                owners.put(dest.name, owners.optString(doc.file.name))
                owners.remove(doc.file.name)
                writeAtomically(fDocOwners, owners.toString())
            }
            val folders = readJsonObject(fFolders)
            if (folders.has(doc.file.name)) {
                folders.put(dest.name, folders.optString(doc.file.name))
                folders.remove(doc.file.name)
                writeAtomically(fFolders, folders.toString())
            }
        }
        return ok
    }

    // ---------- Storage stats ----------
    private fun dirBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { if (it.isFile) total += it.length() }
        return total
    }

    suspend fun computeStorageStats(): StorageStats = withContext(Dispatchers.IO) {
        val allPhotos = photosDir.listFiles().orEmpty().filter { it.isFile }
        val usedNames = collectReferencedPhotoNames()
        var unusedCount = 0
        for (p in allPhotos) if (p.name !in usedNames) unusedCount++
        val fastBytes = if (fastModelFile.exists()) fastModelFile.length() else 0L
        val proBytes = if (proModelFile.exists()) proModelFile.length() else 0L
        val genDir = File(filesDir, "generated_images")
        val qnnDir = File(filesDir, "qnnlibs")

        // Un solo walkTopDown para archivos temporales
        var tmpFilesBytes = 0L
        filesDir.walkTopDown().forEach {
            if (it.isFile && it.extension.equals("tmp", true)) tmpFilesBytes += it.length()
        }

        var trashBytes = 0L
        var vaultBytes = 0L
        val idxFile = File(genDir, "index.json")
        if (idxFile.exists()) {
            runCatching {
                val arr = JSONArray(idxFile.readText())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val fname = o.optString("fileName")
                    if (fname.isBlank()) continue
                    val f = File(genDir, fname)
                    if (!f.isFile) continue
                    if (!o.isNull("deletedAt")) trashBytes += f.length()
                    else if (o.optBoolean("isInVault", false)) vaultBytes += f.length()
                }
            }
        }

        StorageStats(
            modelBytes = fastBytes + proBytes,
            fastModelBytes = fastBytes,
            proModelBytes = proBytes,
            photosBytes = dirBytes(photosDir),
            docsBytes = dirBytes(docsDir),
            cacheBytes = dirBytes(cacheDir),
            unusedPhotosCount = unusedCount,
            imageGalleryBytes = dirBytes(genDir),
            trashBytes = trashBytes,
            vaultBytes = vaultBytes,
            qnnCacheBytes = dirBytes(qnnDir),
            tmpBytes = tmpFilesBytes,
        )
    }

    suspend fun cleanStorage(): Int = withContext(Dispatchers.IO) {
        val usedNames = collectReferencedPhotoNames()
        var removed = 0
        photosDir.listFiles().orEmpty().forEach { f ->
            if (f.isFile && f.name !in usedNames && f.delete()) removed++
        }
        // Un solo walk para .tmp
        filesDir.walkTopDown().forEach { f ->
            if (f.isFile && f.extension.equals("tmp", true) && f.delete()) removed++
        }
        cacheDir.listFiles().orEmpty().forEach { if (it.deleteRecursively()) removed++ }
        removed
    }

    suspend fun computeUsageStats(): UsageStats = withContext(Dispatchers.IO) {
        val contacts = loadContacts()
        var msgCount = 0
        for (c in contacts) {
            if (!c.file.exists()) continue
            val stamp = c.file.lastModified()
            val length = c.file.length()
            val cachedCount = synchronized(messageCache) {
                val cached = messageCache[c.file.path]
                if (cached != null && cached.stamp == stamp && cached.size == length) cached.messages.size else null
            }
            msgCount += cachedCount ?: runCatching {
                JSONArray(c.file.readText()).length()
            }.getOrDefault(0)
        }
        UsageStats(
            totalChats = contacts.count { !it.isGroup },
            totalMessages = msgCount,
            totalDocs = loadDocuments().size,
            totalSkills = loadSkills().size,
            totalNotes = loadNotes().size,
            savedQuizzes = loadSavedQuizzes().size,
            pendingMistakes = loadMistakes().size,
            totalFavorites = loadFavorites().size,
        )
    }
}
