package com.example.data.teledrive

import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.Build
import android.util.Base64
import com.example.data.security.NetworkShield
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

enum class TdAuthState(val label: String) {
    NO_BINARY("Sin motor TDLib"),
    NEEDS_CREDENTIALS("Faltan credenciales"),
    IDLE("Desconectado"),
    INITIALIZING("Iniciando sesión cifrada…"),
    WAIT_PHONE("Esperando teléfono"),
    WAIT_CODE("Esperando código"),
    WAIT_PASSWORD("Esperando clave 2FA"),
    READY("Conectado"),
    LOGGING_OUT("Cerrando sesión…"),
    ERROR("Error"),
}

data class TdLibStatusSnapshot(
    val authState: TdAuthState = TdAuthState.IDLE,
    val statusMessage: String = "",
    val selectedFolderChatId: Long = 0L,
    val selectedFolderTitle: String = "",
    val selectedVirtualFolderPath: String = "",
    val lastSyncedFoldersCount: Int = 0,
)

/**
 * Real TDLib client manager using typed reflection against the user's self-compiled,
 * SHA-256-verified `org.drinkless.tdlib.{Client,TdApi}` AAR.
 *
 * Security & anti-ban guarantees:
 * - Encrypts TDLib's local database inside `filesDir/teledrive_tdlib` (excluded from backups)
 *   using the random 32-byte key from [TeleDriveVault] (zeroed in RAM right after submission).
 * - Routes every auth/list/upload/search call through [TeleDriveRateLimiter.shared].
 * - Automatically detects `FLOOD_WAIT_X` / HTTP 429 and pauses the affected bucket.
 * - Never logs phone numbers, auth codes, 2FA passwords, api_hash, or encryption keys.
 * - Compiles cleanly in builds where `app/libs/tdlib.aar` is not yet bundled.
 */
class TdLibClientManager private constructor() {

    private val _status = MutableStateFlow(
        TdLibStatusSnapshot(
            authState = if (TdLibDetector.isTdLibAvailable()) TdAuthState.IDLE else TdAuthState.NO_BINARY,
        ),
    )
    val status: StateFlow<TdLibStatusSnapshot> = _status.asStateFlow()

    @Volatile
    private var clientInstance: Any? = null

    @Volatile
    private var sendMethod: Method? = null

    @Volatile
    private var resultHandlerInterface: Class<*>? = null

    @Volatile
    private var appContextRef: Context? = null

    private val activeUploadWaiters = ConcurrentHashMap<String, UploadTracker>()
    private val activeMessageWaiters = ConcurrentHashMap<Long, UploadTracker>()
    private val activeFileIdWaiters = ConcurrentHashMap<Int, UploadTracker>()
    private val activeDownloadWaiters = ConcurrentHashMap<Int, DownloadTracker>()
    private val knownChats = ConcurrentHashMap<Long, KnownChat>()

    private data class KnownChat(
        val chatId: Long,
        val title: String,
        val isChannel: Boolean,
    )

    private class UploadTracker(
        val localPath: String,
        val deferred: CompletableDeferred<Result<Unit>>,
        val onProgress: (Int) -> Unit,
        @Volatile var messageId: Long = 0L,
        @Volatile var fileId: Int = 0,
    )

    private class DownloadTracker(
        val deferred: CompletableDeferred<Result<String>>,
        val onProgress: (Int) -> Unit,
    )

    @Synchronized
    fun startIfReady(context: Context): Result<Unit> {
        val appCtx = context.applicationContext
        appContextRef = appCtx

        if (!TdLibDetector.isTdLibAvailable()) {
            _status.value = _status.value.copy(
                authState = TdAuthState.NO_BINARY,
                statusMessage = "Falta compilar e incluir tdlib-arm64.aar.",
            )
            return Result.failure(IllegalStateException("Motor TDLib no incluido en esta compilación."))
        }

        val vault = TeleDriveVault(appCtx)
        val creds = vault.getTelegramCredentials()
        if (creds == null) {
            _status.value = _status.value.copy(
                authState = TdAuthState.NEEDS_CREDENTIALS,
                statusMessage = "Guarda tu api_id y api_hash en Ajustes antes de iniciar sesión.",
            )
            return Result.failure(IllegalStateException("Faltan api_id y api_hash."))
        }

        if (clientInstance != null) return Result.success(Unit)

        return runCatching {
            _status.value = _status.value.copy(
                authState = TdAuthState.INITIALIZING,
                statusMessage = "Inicializando TDLib con base de datos cifrada…",
            )
            val clientClass = Class.forName("org.drinkless.tdlib.Client")
            val resultHandlerCls = Class.forName("org.drinkless.tdlib.Client\$ResultHandler")
            val exceptionHandlerCls = Class.forName("org.drinkless.tdlib.Client\$ExceptionHandler")
            val tdFunctionCls = runCatching {
                Class.forName("org.drinkless.tdlib.TdApi\$Function")
            }.getOrNull()

            resultHandlerInterface = resultHandlerCls
            sendMethod = tdFunctionCls?.let { fnCls ->
                runCatching { clientClass.getMethod("send", fnCls, resultHandlerCls) }.getOrNull()
            } ?: clientClass.methods.firstOrNull { m ->
                m.name == "send" &&
                    m.parameterCount == 2 &&
                    resultHandlerCls.isAssignableFrom(m.parameterTypes[1])
            } ?: error("No se encontró Client.send(TdApi.Function, ResultHandler) en la versión de TDLib.")

            val updateHandler = Proxy.newProxyInstance(
                resultHandlerCls.classLoader,
                arrayOf(resultHandlerCls),
            ) { _, method, args ->
                if (method.name == "onResult" && args != null && args.isNotEmpty()) {
                    handleUpdate(args[0])
                }
                null
            }

            val errHandler = Proxy.newProxyInstance(
                exceptionHandlerCls.classLoader,
                arrayOf(exceptionHandlerCls),
            ) { _, method, args ->
                if (method.name == "onException" && args != null && args.isNotEmpty()) {
                    val t = args[0] as? Throwable
                    val clean = NetworkShield.scrubSensitiveTokens(t?.message ?: "Error interno de TDLib")
                    _status.value = _status.value.copy(statusMessage = clean)
                }
                null
            }

            val createMethod = clientClass.getMethod(
                "create",
                resultHandlerCls,
                exceptionHandlerCls,
                exceptionHandlerCls,
            )
            clientInstance = createMethod.invoke(null, updateHandler, errHandler, errHandler)
            Unit
        }.onFailure { err ->
            clientInstance = null
            _status.value = _status.value.copy(
                authState = TdAuthState.ERROR,
                statusMessage = NetworkShield.scrubSensitiveTokens(err.message ?: "No se pudo iniciar TDLib."),
            )
        }
    }

    suspend fun submitPhoneNumber(rawPhone: String): Result<Unit> {
        val cleaned = rawPhone.trim().filter { it.isDigit() || it == '+' }
        if (!cleaned.startsWith("+") || cleaned.length < 8 || cleaned.length > 18) {
            return Result.failure(IllegalArgumentException("Usa formato internacional, ej. +34600111222."))
        }
        val gate = TeleDriveRateLimiter.shared.tryAcquire(TeleDriveBucket.AUTH)
        if (!gate.allowed) return Result.failure(IllegalStateException(gate.reason))
        return sendTypedRequest(
            "org.drinkless.tdlib.TdApi\$SetAuthenticationPhoneNumber",
            mapOf("phoneNumber" to cleaned),
            TeleDriveBucket.AUTH,
        ).map { Unit }
    }

    suspend fun submitAuthCode(rawCode: String): Result<Unit> {
        val code = rawCode.trim().filter(Char::isDigit)
        if (code.length < 4 || code.length > 8) {
            return Result.failure(IllegalArgumentException("Código inválido."))
        }
        val gate = TeleDriveRateLimiter.shared.tryAcquire(TeleDriveBucket.AUTH)
        if (!gate.allowed) return Result.failure(IllegalStateException(gate.reason))
        return sendTypedRequest(
            "org.drinkless.tdlib.TdApi\$CheckAuthenticationCode",
            mapOf("code" to code),
            TeleDriveBucket.AUTH,
        ).map { Unit }
    }

    suspend fun submitTwoFactorPassword(rawPassword: String): Result<Unit> {
        if (rawPassword.isEmpty()) {
            return Result.failure(IllegalArgumentException("Ingresa tu contraseña 2FA."))
        }
        val gate = TeleDriveRateLimiter.shared.tryAcquire(TeleDriveBucket.AUTH)
        if (!gate.allowed) return Result.failure(IllegalStateException(gate.reason))
        return sendTypedRequest(
            "org.drinkless.tdlib.TdApi\$CheckAuthenticationPassword",
            mapOf("password" to rawPassword),
            TeleDriveBucket.AUTH,
        ).map { Unit }
    }

    suspend fun logOut(): Result<Unit> {
        val gate = TeleDriveRateLimiter.shared.tryAcquire(TeleDriveBucket.AUTH)
        if (!gate.allowed) return Result.failure(IllegalStateException(gate.reason))
        _status.value = _status.value.copy(authState = TdAuthState.LOGGING_OUT, statusMessage = "Cerrando sesión…")
        return sendTypedRequest("org.drinkless.tdlib.TdApi\$LogOut", emptyMap(), TeleDriveBucket.AUTH).map { Unit }
    }

    fun selectFolder(chatId: Long, title: String, virtualFolderPath: String = "") {
        _status.value = _status.value.copy(
            selectedFolderChatId = chatId,
            selectedFolderTitle = title,
            selectedVirtualFolderPath = TeleDrivePaths.normalizePath(virtualFolderPath),
        )
    }

    fun selectVirtualFolderPath(path: String) {
        _status.value = _status.value.copy(
            selectedVirtualFolderPath = TeleDrivePaths.normalizePath(path),
        )
    }

    /** Creates a private Telegram channel (broadcast channel without username) with anti-ban limits. */
    suspend fun createPrivateChannel(
        context: Context,
        rawTitle: String,
        description: String = "Carpeta privada de TeleDrive (Chat Local).",
    ): Result<TeleDriveFolderEntity> = withContext(Dispatchers.IO) {
        if (_status.value.authState != TdAuthState.READY) {
            return@withContext Result.failure(IllegalStateException("Inicia sesión en Telegram primero."))
        }
        val title = TeleDrivePaths.sanitizeChannelTitle(rawTitle)
        if (title.length < 2) {
            return@withContext Result.failure(IllegalArgumentException("Escribe un nombre válido (mínimo 2 caracteres)."))
        }
        val gate = TeleDriveRateLimiter.shared.tryAcquire(TeleDriveBucket.CREATE_CHANNEL)
        if (!gate.allowed) {
            return@withContext Result.failure(IllegalStateException(gate.reason))
        }

        val chatObj = sendTypedRequest(
            "org.drinkless.tdlib.TdApi\$CreateNewSupergroupChat",
            mapOf(
                "title" to title,
                "isForum" to false,
                "isChannel" to true,
                "description" to description.take(200),
                "messageAutoDeleteTime" to 0,
                "forImport" to false,
            ),
            TeleDriveBucket.CREATE_CHANNEL,
        ).getOrElse { return@withContext Result.failure(it) }

        val chatId = (getField(chatObj, "id") as? Long)
            ?: return@withContext Result.failure(IllegalStateException("TDLib no devolvió el ID del canal."))
        cacheKnownChat(chatObj)
        val folder = TeleDriveFolderEntity(
            chatId = chatId,
            title = title,
            isPrivate = true,
            lastSyncedAtMs = System.currentTimeMillis(),
        )
        TeleDriveDatabase.getInstance(context.applicationContext).teleDriveDao().upsertFolders(listOf(folder))
        selectFolder(chatId, title, "")
        Result.success(folder)
    }

    /**
     * Safely provisions starter private channels (one by one with 6.5s spacing) plus local
     * virtual subfolders in Room (zero extra Telegram calls). Skips already-existing channels.
     */
    suspend fun createStarterStructure(
        context: Context,
        existingFolders: List<TeleDriveFolderEntity>,
        onProgress: (String) -> Unit,
    ): Result<String> = withContext(Dispatchers.IO) {
        if (_status.value.authState != TdAuthState.READY) {
            return@withContext Result.failure(IllegalStateException("Inicia sesión en Telegram primero."))
        }
        val dao = TeleDriveDatabase.getInstance(context.applicationContext).teleDriveDao()
        val existingByTitle = existingFolders.associateBy { it.title.trim().lowercase(Locale.ROOT) }
        var createdChannels = 0
        var reusedChannels = 0
        var createdSubfolders = 0
        var firstChatId = 0L
        var firstTitle = ""

        for ((index, preset) in TeleDrivePaths.starterPresets.withIndex()) {
            val existing = existingByTitle[preset.title.lowercase(Locale.ROOT)]
            val targetChatId: Long
            if (existing != null) {
                targetChatId = existing.chatId
                reusedChannels++
                onProgress("Canal ya existe: ${preset.title}. Creando subcarpetas locales…")
            } else {
                onProgress("Creando canal privado ${index + 1}/${TeleDrivePaths.starterPresets.size}: ${preset.title}…")
                val res = createPrivateChannel(context, preset.title, preset.description)
                if (res.isFailure) {
                    val err = NetworkShield.scrubSensitiveTokens(res.exceptionOrNull()?.message.orEmpty())
                    if (createdChannels > 0 || reusedChannels > 0) {
                        return@withContext Result.success(
                            "Creados $createdChannels canales y $createdSubfolders subcarpetas. Pausado por seguridad: $err",
                        )
                    }
                    return@withContext Result.failure(IllegalStateException(err))
                }
                targetChatId = res.getOrThrow().chatId
                createdChannels++
                if (index < TeleDrivePaths.starterPresets.lastIndex) {
                    onProgress("Pausa anti-baneo (6.5s) antes del siguiente canal…")
                    kotlinx.coroutines.delay(6_500L)
                }
            }

            if (firstChatId == 0L) {
                firstChatId = targetChatId
                firstTitle = preset.title
            }

            for (sub in preset.subfolders) {
                val cleanPath = TeleDrivePaths.normalizePath(sub)
                if (cleanPath.isNotEmpty() && dao.findVirtualFolder(targetChatId, cleanPath) == null) {
                    val inserted = dao.insertVirtualFolder(
                        TeleDriveVirtualFolderEntity(
                            chatId = targetChatId,
                            parentId = 0L,
                            name = cleanPath,
                            fullPath = cleanPath,
                        ),
                    )
                    if (inserted > 0L) createdSubfolders++
                }
            }
        }

        if (firstChatId != 0L) {
            selectFolder(firstChatId, firstTitle, "")
        }
        Result.success(
            "Listo: $createdChannels canales nuevos ($reusedChannels existentes) y $createdSubfolders carpetas/subcarpetas locales.",
        )
    }

    /** Loads Saved Messages + Telegram chats via LoadChats/GetChats using UpdateNewChat cache to avoid flooding. */
    suspend fun loadChatsAndCacheFolders(context: Context): Result<List<TeleDriveFolderEntity>> =
        withContext(Dispatchers.IO) {
            if (_status.value.authState != TdAuthState.READY) {
                return@withContext Result.failure(IllegalStateException("Inicia sesión en Telegram primero."))
            }
            val gate = TeleDriveRateLimiter.shared.tryAcquire(TeleDriveBucket.CHAT_LIST)
            if (!gate.allowed) {
                return@withContext Result.failure(IllegalStateException(gate.reason))
            }

            val now = System.currentTimeMillis()
            val foldersById = linkedMapOf<Long, TeleDriveFolderEntity>()

            // 1. Always include "Mensajes guardados" (user's own private cloud chat) via GetMe + CreatePrivateChat.
            val meObj = sendTypedRequest(
                "org.drinkless.tdlib.TdApi\$GetMe",
                emptyMap(),
                TeleDriveBucket.CHAT_LIST,
            ).getOrNull()
            val myUserId = (meObj?.let { getField(it, "id") } as? Long) ?: 0L
            if (myUserId > 0L) {
                sendTypedRequest(
                    "org.drinkless.tdlib.TdApi\$CreatePrivateChat",
                    mapOf("userId" to myUserId, "force" to false),
                    TeleDriveBucket.CHAT_LIST,
                ).getOrNull()?.let { savedChat ->
                    cacheKnownChat(savedChat)
                    val savedId = (getField(savedChat, "id") as? Long) ?: myUserId
                    foldersById[savedId] = TeleDriveFolderEntity(
                        chatId = savedId,
                        title = "Mensajes guardados",
                        isPrivate = true,
                        lastSyncedAtMs = now,
                    )
                }
            }

            // 2. Ask TDLib to fetch the main chat list from Telegram servers (404 means already fully loaded).
            val mainList = runCatching {
                Class.forName("org.drinkless.tdlib.TdApi\$ChatListMain").getDeclaredConstructor().newInstance()
            }.getOrNull()
            if (mainList != null) {
                sendTypedRequest(
                    "org.drinkless.tdlib.TdApi\$LoadChats",
                    mapOf("chatList" to mainList, "limit" to 50),
                    TeleDriveBucket.CHAT_LIST,
                )
                // Give UpdateNewChat callbacks a short window to populate the in-memory map.
                kotlinx.coroutines.delay(350L)
            }

            val getChatsFields = buildMap<String, Any> {
                if (mainList != null) put("chatList", mainList)
                put("limit", 50)
            }
            val chatsRes = sendTypedRequest(
                "org.drinkless.tdlib.TdApi\$GetChats",
                getChatsFields,
                TeleDriveBucket.CHAT_LIST,
            )
            val chatIds = (chatsRes.getOrNull()?.let { getField(it, "chatIds") } as? LongArray)?.take(50)
                ?: emptyList()

            for (chatId in chatIds) {
                if (chatId == TELEGRAM_SERVICE_CHAT_ID || chatId == myUserId) continue
                val cached = knownChats[chatId] ?: run {
                    val chatObj = sendTypedRequest(
                        "org.drinkless.tdlib.TdApi\$GetChat",
                        mapOf("chatId" to chatId),
                        TeleDriveBucket.CHAT_LIST,
                    ).getOrNull() ?: return@run null
                    cacheKnownChat(chatObj)
                } ?: continue
                if (cached.title.isNotBlank()) {
                    val label = if (cached.isChannel) cached.title else cached.title
                    foldersById[chatId] = TeleDriveFolderEntity(
                        chatId = chatId,
                        title = label.take(120),
                        isPrivate = true,
                        lastSyncedAtMs = now,
                    )
                }
            }

            // Include any additional channels already delivered via UpdateNewChat.
            for (cached in knownChats.values) {
                if (cached.chatId == TELEGRAM_SERVICE_CHAT_ID || cached.chatId == myUserId) continue
                if (cached.isChannel && cached.title.isNotBlank() && !foldersById.containsKey(cached.chatId)) {
                    foldersById[cached.chatId] = TeleDriveFolderEntity(
                        chatId = cached.chatId,
                        title = cached.title.take(120),
                        isPrivate = true,
                        lastSyncedAtMs = now,
                    )
                }
            }

            val folders = foldersById.values.toList()
            val dao = TeleDriveDatabase.getInstance(context.applicationContext).teleDriveDao()
            dao.deleteFolderById(TELEGRAM_SERVICE_CHAT_ID)
            if (folders.isNotEmpty()) dao.upsertFolders(folders)
            // Clear invalid selection if it was Telegram's read-only 777000 notification chat.
            if (_status.value.selectedFolderChatId == TELEGRAM_SERVICE_CHAT_ID) {
                _status.value = _status.value.copy(selectedFolderChatId = 0L, selectedFolderTitle = "")
            }
            _status.value = _status.value.copy(lastSyncedFoldersCount = folders.size)
            Result.success(folders)
        }

    /**
     * Fetches a paginated page of files/photos/videos/audio from a Telegram channel.
     * Calls `OpenChat` first so TDLib syncs message history from Telegram instead of returning 0/1 items,
     * and persists results into Room's local metadata index (`teledrive_cached_files`).
     */
    suspend fun listChannelFiles(
        chatId: Long,
        fromMessageId: Long = 0L,
        limit: Int = 50,
        context: Context? = null,
    ): Result<Pair<List<ExplorerFileItem>, Long>> = withContext(Dispatchers.IO) {
        if (_status.value.authState != TdAuthState.READY) {
            return@withContext Result.failure(IllegalStateException("Inicia sesión en Telegram primero."))
        }
        val gate = TeleDriveRateLimiter.shared.tryAcquire(TeleDriveBucket.SEARCH_PAGE)
        if (!gate.allowed) {
            return@withContext Result.failure(IllegalStateException(gate.reason))
        }

        if (fromMessageId == 0L) {
            sendTypedRequest(
                "org.drinkless.tdlib.TdApi\$OpenChat",
                mapOf("chatId" to chatId),
                TeleDriveBucket.SEARCH_PAGE,
            )
            kotlinx.coroutines.delay(180L)
        }

        var messagesObj = sendTypedRequest(
            "org.drinkless.tdlib.TdApi\$GetChatHistory",
            mapOf(
                "chatId" to chatId,
                "fromMessageId" to fromMessageId,
                "offset" to 0,
                "limit" to limit.coerceIn(1, 100),
                "onlyLocal" to false,
            ),
            TeleDriveBucket.SEARCH_PAGE,
        ).getOrElse { return@withContext Result.failure(it) }

        var extracted = TdLibMessageExtractor.extractFiles(chatId, messagesObj)
        // TDLib occasionally returns an empty first page right after OpenChat while syncing from servers.
        if (fromMessageId == 0L && extracted.first.isEmpty()) {
            kotlinx.coroutines.delay(450L)
            sendTypedRequest(
                "org.drinkless.tdlib.TdApi\$GetChatHistory",
                mapOf(
                    "chatId" to chatId,
                    "fromMessageId" to 0L,
                    "offset" to 0,
                    "limit" to limit.coerceIn(1, 100),
                    "onlyLocal" to false,
                ),
                TeleDriveBucket.SEARCH_PAGE,
            ).getOrNull()?.let { retryObj ->
                messagesObj = retryObj
                extracted = TdLibMessageExtractor.extractFiles(chatId, messagesObj)
            }
        }

        val ctx = context?.applicationContext ?: appContextRef
        if (ctx != null && extracted.first.isNotEmpty()) {
            cacheItemsInRoom(ctx, extracted.first)
        }
        Result.success(extracted)
    }

    /**
     * Safely scans up to 6 TeleDrive channels (spaced by 850 ms) to populate the local
     * "Recientes en la nube" Room index without hammering Telegram APIs.
     */
    suspend fun syncRecentCloudFiles(
        context: Context,
        folders: List<TeleDriveFolderEntity>,
        onProgress: (String) -> Unit = {},
    ): Result<Int> = withContext(Dispatchers.IO) {
        if (_status.value.authState != TdAuthState.READY) {
            return@withContext Result.failure(IllegalStateException("Inicia sesión en Telegram primero."))
        }
        val targets = folders
            .filter { it.chatId != TELEGRAM_SERVICE_CHAT_ID }
            .sortedByDescending { it.title.startsWith("TD ·") || it.title == "Mensajes guardados" }
            .take(6)
        if (targets.isEmpty()) return@withContext Result.success(0)

        var totalFound = 0
        var scanned = 0
        for ((idx, folder) in targets.withIndex()) {
            onProgress("Sincronizando ${folder.title} (${idx + 1}/${targets.size})…")
            val res = listChannelFiles(folder.chatId, fromMessageId = 0L, limit = 30, context = context)
            if (res.isSuccess) {
                totalFound += res.getOrThrow().first.size
                scanned++
            } else {
                val msg = res.exceptionOrNull()?.message.orEmpty()
                if (msg.contains("FLOOD_WAIT", ignoreCase = true) || msg.contains("anti-baneo", ignoreCase = true)) {
                    return@withContext Result.failure(IllegalStateException(msg))
                }
            }
            if (idx < targets.lastIndex) {
                kotlinx.coroutines.delay(850L)
            }
        }
        Result.success(totalFound)
    }

    private suspend fun cacheItemsInRoom(context: Context, items: List<ExplorerFileItem>) {
        val now = System.currentTimeMillis()
        val entities = items.map { item ->
            TeleDriveCachedFileEntity(
                id = item.id,
                chatId = item.chatId,
                messageId = item.messageId,
                fileId = item.fileId,
                fileName = item.fileName,
                category = item.category.name,
                mimeType = item.mimeType,
                sizeBytes = item.sizeBytes,
                dateMs = item.dateMs,
                folderPath = item.folderPath,
                caption = item.caption,
                localPath = item.localPath,
                isDownloaded = item.isDownloaded,
                thumbnailLocalPath = item.thumbnailLocalPath,
                cachedAtMs = now,
            )
        }
        runCatching {
            TeleDriveDatabase.getInstance(context).teleDriveDao().upsertCachedFiles(entities)
        }
    }

    /** Downloads a TDLib file asynchronously with real-time UpdateFile progress respecting anti-ban limits. */
    suspend fun downloadFile(
        fileId: Int,
        priority: Int = 16,
        onProgress: (Int) -> Unit = {},
    ): Result<String> = withContext(Dispatchers.IO) {
        if (_status.value.authState != TdAuthState.READY) {
            return@withContext Result.failure(IllegalStateException("Inicia sesión en Telegram primero."))
        }
        if (fileId == 0) {
            return@withContext Result.failure(IllegalArgumentException("Archivo inválido."))
        }
        val gate = TeleDriveRateLimiter.shared.tryAcquire(TeleDriveBucket.DOWNLOAD_CHUNK)
        if (!gate.allowed) {
            return@withContext Result.failure(IllegalStateException(gate.reason))
        }

        val deferred = CompletableDeferred<Result<String>>()
        activeDownloadWaiters[fileId] = DownloadTracker(deferred, onProgress)

        val initRes = sendTypedRequest(
            "org.drinkless.tdlib.TdApi\$DownloadFile",
            mapOf(
                "fileId" to fileId,
                "priority" to priority.coerceIn(1, 32),
                "offset" to 0L,
                "limit" to 0L,
                "synchronous" to false,
            ),
            TeleDriveBucket.DOWNLOAD_CHUNK,
        )
        if (initRes.isFailure) {
            activeDownloadWaiters.remove(fileId)
            return@withContext Result.failure(initRes.exceptionOrNull()!!)
        }

        // Fast-path if TDLib already has the full file on disk.
        initRes.getOrNull()?.let { fileObj ->
            val local = getField(fileObj, "local")
            val completed = (local?.let { getField(it, "isDownloadingCompleted") } as? Boolean) == true
            val path = (local?.let { getField(it, "path") } as? String).orEmpty()
            if (completed && path.isNotBlank() && File(path).exists()) {
                activeDownloadWaiters.remove(fileId)
                onProgress(100)
                return@withContext Result.success(path)
            }
        }

        val finalResult = deferred.await()
        activeDownloadWaiters.remove(fileId)
        finalResult
    }

    /** Uploads a staged file sequentially with `supportsStreaming = true` for videos and cleans up cache afterward. */
    suspend fun uploadStagedFile(
        context: Context,
        job: TeleDriveUploadJobEntity,
        targetChatId: Long,
        onProgress: (Int) -> Unit,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (_status.value.authState != TdAuthState.READY) {
            return@withContext Result.failure(IllegalStateException("Inicia sesión en Telegram antes de subir."))
        }
        if (targetChatId == TELEGRAM_SERVICE_CHAT_ID) {
            return@withContext Result.failure(
                IllegalStateException("El chat 'Telegram' es solo de avisos. Elige 'Mensajes guardados' o un canal privado."),
            )
        }
        val file = File(job.localStagingPath)
        if (!file.exists()) {
            return@withContext Result.failure(IllegalStateException("El archivo temporal ya no existe."))
        }

        val gate = TeleDriveRateLimiter.shared.tryAcquire(TeleDriveBucket.UPLOAD_SEND)
        if (!gate.allowed) {
            return@withContext Result.failure(IllegalStateException(gate.reason))
        }

        val contentObj = buildInputMessageContent(file.absolutePath, job)
            .getOrElse { return@withContext Result.failure(it) }

        val waiter = CompletableDeferred<Result<Unit>>()
        val tracker = UploadTracker(file.absolutePath, waiter, onProgress)
        activeUploadWaiters[file.absolutePath] = tracker

        val sendRes = sendTypedRequest(
            "org.drinkless.tdlib.TdApi\$SendMessage",
            mapOf(
                "chatId" to targetChatId,
                "inputMessageContent" to contentObj,
            ),
            TeleDriveBucket.UPLOAD_SEND,
        )
        if (sendRes.isFailure) {
            cleanupUploadTracker(tracker)
            return@withContext Result.failure(sendRes.exceptionOrNull()!!)
        }

        val pendingMsg = sendRes.getOrNull()
        if (pendingMsg != null) {
            val msgId = (getField(pendingMsg, "id") as? Long) ?: 0L
            if (msgId != 0L) {
                tracker.messageId = msgId
                activeMessageWaiters[msgId] = tracker
            }
            val fileId = extractFileIdFromMessage(pendingMsg)
            if (fileId != 0) {
                tracker.fileId = fileId
                activeFileIdWaiters[fileId] = tracker
            }
        }

        val uploadResult = waiter.await()
        cleanupUploadTracker(tracker)
        if (uploadResult.isSuccess) {
            TeleDriveFileStager.deleteStagedFileSafely(context.applicationContext, file.absolutePath)
        }
        uploadResult
    }

    private fun cleanupUploadTracker(tracker: UploadTracker) {
        activeUploadWaiters.remove(tracker.localPath)
        if (tracker.messageId != 0L) activeMessageWaiters.remove(tracker.messageId)
        if (tracker.fileId != 0) activeFileIdWaiters.remove(tracker.fileId)
    }

    private fun extractFileIdFromMessage(messageObj: Any): Int {
        val content = getField(messageObj, "content") ?: return 0
        val fileObj = when (content.javaClass.name) {
            "org.drinkless.tdlib.TdApi\$MessageDocument" ->
                getField(content, "document")?.let { getField(it, "document") }
            "org.drinkless.tdlib.TdApi\$MessageVideo" ->
                getField(content, "video")?.let { getField(it, "video") }
            else -> null
        } ?: return 0
        return (getField(fileObj, "id") as? Int) ?: 0
    }

    private fun buildInputMessageContent(localPath: String, job: TeleDriveUploadJobEntity): Result<Any> {
        return runCatching {
            val inputLocalCls = Class.forName("org.drinkless.tdlib.TdApi\$InputFileLocal")
            val inputLocal = inputLocalCls.getConstructor(String::class.java).newInstance(localPath)
            val captionText = TeleDrivePaths.buildUploadCaption(job.targetFolderPath, job.displayName)
            val captionObj = if (captionText.isNotBlank()) buildFormattedText(captionText) else null
            val isVideo = job.mimeType.startsWith("video/", ignoreCase = true) ||
                localPath.substringAfterLast('.', "").lowercase(Locale.ROOT) in VIDEO_EXTENSIONS

            if (isVideo) {
                val vidCls = Class.forName("org.drinkless.tdlib.TdApi\$InputMessageVideo")
                val vid = vidCls.getDeclaredConstructor().newInstance()
                val (vWidth, vHeight, vDurSec) = readVideoMetadata(localPath)
                val videoField = vidCls.getField("video")
                if (videoField.type.isAssignableFrom(inputLocal.javaClass)) {
                    // Older TDLib schema: InputMessageVideo.video is TdApi.InputFile
                    videoField.set(vid, inputLocal)
                } else {
                    // Newer TDLib schema: InputMessageVideo.video is a wrapper struct (e.g. TdApi.InputVideo)
                    val wrapper = buildInputMediaWrapper(
                        wrapperCls = videoField.type,
                        inputLocal = inputLocal,
                        preferredFileField = "video",
                    )
                    if (vWidth > 0) setField(wrapper, "width", vWidth)
                    if (vHeight > 0) setField(wrapper, "height", vHeight)
                    if (vDurSec > 0) setField(wrapper, "duration", vDurSec)
                    setField(wrapper, "supportsStreaming", true)
                    setField(wrapper, "addedStickerFileIds", IntArray(0))
                    videoField.set(vid, wrapper)
                }
                if (vWidth > 0) setField(vid, "width", vWidth)
                if (vHeight > 0) setField(vid, "height", vHeight)
                if (vDurSec > 0) setField(vid, "duration", vDurSec)
                setField(vid, "supportsStreaming", true)
                setField(vid, "addedStickerFileIds", IntArray(0))
                if (captionObj != null) setField(vid, "caption", captionObj)
                check(videoField.get(vid) != null) { "No se pudo adjuntar el video (${videoField.type.simpleName})." }
                vid
            } else {
                val docCls = Class.forName("org.drinkless.tdlib.TdApi\$InputMessageDocument")
                val doc = docCls.getDeclaredConstructor().newInstance()
                val docField = docCls.getField("document")
                if (docField.type.isAssignableFrom(inputLocal.javaClass)) {
                    docField.set(doc, inputLocal)
                } else {
                    val wrapper = buildInputMediaWrapper(
                        wrapperCls = docField.type,
                        inputLocal = inputLocal,
                        preferredFileField = "document",
                    )
                    // Preserve original format & quality (.jpg, .png, .webp, .mp3, .zip, .rar, etc.)
                    setField(wrapper, "disableContentTypeDetection", true)
                    docField.set(doc, wrapper)
                }
                setField(doc, "disableContentTypeDetection", true)
                if (captionObj != null) setField(doc, "caption", captionObj)
                check(docField.get(doc) != null) { "No se pudo adjuntar el documento (${docField.type.simpleName})." }
                doc
            }
        }
    }

    private fun buildInputMediaWrapper(
        wrapperCls: Class<*>,
        inputLocal: Any,
        preferredFileField: String,
    ): Any {
        val wrapper = wrapperCls.getDeclaredConstructor().newInstance()
        val preferred = runCatching { wrapperCls.getField(preferredFileField) }.getOrNull()
        val targetField = if (preferred != null && preferred.type.isAssignableFrom(inputLocal.javaClass)) {
            preferred
        } else {
            wrapperCls.fields.firstOrNull { it.type.isAssignableFrom(inputLocal.javaClass) }
        } ?: error(
            "No se encontró campo InputFile en ${wrapperCls.simpleName} para adjuntar el archivo.",
        )
        targetField.set(wrapper, inputLocal)
        return wrapper
    }

    private fun readVideoMetadata(localPath: String): Triple<Int, Int, Int> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(localPath)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            Triple(width, height, (durMs / 1000L).toInt().coerceAtLeast(0))
        } catch (_: Throwable) {
            Triple(0, 0, 0)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun buildFormattedText(text: String): Any? {
        return runCatching {
            val ftCls = Class.forName("org.drinkless.tdlib.TdApi\$FormattedText")
            val ft = ftCls.getDeclaredConstructor().newInstance()
            setField(ft, "text", text)
            val entityCls = Class.forName("org.drinkless.tdlib.TdApi\$TextEntity")
            val emptyEntities = java.lang.reflect.Array.newInstance(entityCls, 0)
            setField(ft, "entities", emptyEntities)
            ft
        }.getOrNull()
    }

    private fun handleUpdate(obj: Any?) {
        if (obj == null) return
        when (obj.javaClass.name) {
            "org.drinkless.tdlib.TdApi\$UpdateAuthorizationState" -> {
                val stateObj = getField(obj, "authorizationState") ?: return
                handleAuthStateChange(stateObj)
            }
            "org.drinkless.tdlib.TdApi\$UpdateNewChat" -> {
                val chatObj = getField(obj, "chat") ?: return
                cacheKnownChat(chatObj)
            }
            "org.drinkless.tdlib.TdApi\$UpdateChatTitle" -> {
                val chatId = (getField(obj, "chatId") as? Long) ?: return
                val title = (getField(obj, "title") as? String)?.trim().orEmpty()
                if (title.isNotEmpty()) {
                    val prev = knownChats[chatId]
                    knownChats[chatId] = KnownChat(chatId, title, prev?.isChannel ?: false)
                }
            }
            "org.drinkless.tdlib.TdApi\$UpdateFile" -> {
                val fileObj = getField(obj, "file") ?: return
                handleFileProgress(fileObj)
            }
            "org.drinkless.tdlib.TdApi\$UpdateMessageSendSucceeded" -> {
                val oldId = (getField(obj, "oldMessageId") as? Long) ?: return
                val tracker = activeMessageWaiters[oldId] ?: return
                tracker.onProgress(100)
                tracker.deferred.complete(Result.success(Unit))
            }
            "org.drinkless.tdlib.TdApi\$UpdateMessageSendFailed" -> {
                val oldId = (getField(obj, "oldMessageId") as? Long) ?: return
                val tracker = activeMessageWaiters[oldId] ?: return
                val errObj = getField(obj, "error")
                val rawMsg = (errObj?.let { getField(it, "message") } as? String).orEmpty()
                    .ifBlank { "Telegram rechazó el envío del archivo." }
                val clean = handleTdError(rawMsg, TeleDriveBucket.UPLOAD_SEND)
                tracker.deferred.complete(Result.failure(IllegalStateException(clean)))
            }
        }
    }

    private fun cacheKnownChat(chatObj: Any): KnownChat? {
        val chatId = (getField(chatObj, "id") as? Long) ?: return null
        val title = (getField(chatObj, "title") as? String)?.trim().orEmpty()
        if (title.isEmpty()) return null
        val typeObj = getField(chatObj, "type")
        val isChannel = typeObj != null &&
            typeObj.javaClass.name == "org.drinkless.tdlib.TdApi\$ChatTypeSupergroup" &&
            ((getField(typeObj, "isChannel") as? Boolean) == true)
        return KnownChat(chatId, title, isChannel).also { knownChats[chatId] = it }
    }

    private fun handleAuthStateChange(stateObj: Any) {
        when (stateObj.javaClass.name) {
            "org.drinkless.tdlib.TdApi\$AuthorizationStateWaitTdlibParameters" -> sendTdlibParameters()
            "org.drinkless.tdlib.TdApi\$AuthorizationStateWaitEncryptionKey" -> sendLegacyEncryptionKey()
            "org.drinkless.tdlib.TdApi\$AuthorizationStateWaitPhoneNumber" ->
                _status.value = _status.value.copy(authState = TdAuthState.WAIT_PHONE, statusMessage = "Ingresa tu número con código de país.")
            "org.drinkless.tdlib.TdApi\$AuthorizationStateWaitCode" ->
                _status.value = _status.value.copy(authState = TdAuthState.WAIT_CODE, statusMessage = "Ingresa el código que te envió Telegram.")
            "org.drinkless.tdlib.TdApi\$AuthorizationStateWaitPassword" ->
                _status.value = _status.value.copy(authState = TdAuthState.WAIT_PASSWORD, statusMessage = "Ingresa tu contraseña de verificación en 2 pasos.")
            "org.drinkless.tdlib.TdApi\$AuthorizationStateReady" ->
                _status.value = _status.value.copy(authState = TdAuthState.READY, statusMessage = "Sesión segura activa.")
            "org.drinkless.tdlib.TdApi\$AuthorizationStateClosed" -> {
                clientInstance = null
                _status.value = _status.value.copy(authState = TdAuthState.IDLE, statusMessage = "Sesión cerrada.")
            }
        }
    }

    private fun handleFileProgress(fileObj: Any) {
        val local = getField(fileObj, "local") ?: return
        val remote = getField(fileObj, "remote") ?: return
        val localPath = getField(local, "path") as? String
        val fileId = (getField(fileObj, "id") as? Int) ?: 0
        val totalSize = ((getField(fileObj, "expectedSize") as? Long) ?: 0L)
            .takeIf { it > 0L } ?: ((getField(fileObj, "size") as? Long) ?: 0L)

        // 1. Track active downloads.
        if (fileId != 0) {
            activeDownloadWaiters[fileId]?.let { dlTracker ->
                val downloadedSize = (getField(local, "downloadedSize") as? Long) ?: 0L
                if (totalSize > 0L) {
                    val pct = ((downloadedSize * 100L) / totalSize).toInt().coerceIn(0, 100)
                    dlTracker.onProgress(pct)
                }
                val dlDone = (getField(local, "isDownloadingCompleted") as? Boolean) == true
                if (dlDone && !localPath.isNullOrBlank()) {
                    dlTracker.onProgress(100)
                    dlTracker.deferred.complete(Result.success(localPath))
                }
            }
        }

        // 2. Track active uploads.
        val tracker = (localPath?.let { activeUploadWaiters[it] })
            ?: (if (fileId != 0) activeFileIdWaiters[fileId] else null)
            ?: return

        val uploadedSize = (getField(remote, "uploadedSize") as? Long) ?: 0L
        if (totalSize > 0L) {
            val pct = ((uploadedSize * 100L) / totalSize).toInt().coerceIn(0, 100)
            tracker.onProgress(pct)
        }
        val completed = (getField(remote, "isUploadingCompleted") as? Boolean) ?: false
        if (completed) {
            tracker.onProgress(100)
            tracker.deferred.complete(Result.success(Unit))
        }
    }

    private fun sendTdlibParameters() {
        val ctx = appContextRef ?: return
        val vault = TeleDriveVault(ctx)
        val creds = vault.getTelegramCredentials() ?: run {
            _status.value = _status.value.copy(authState = TdAuthState.NEEDS_CREDENTIALS)
            return
        }
        val keyBytes = decodeDbKeyBytes(vault)
        try {
            val dbDir = File(ctx.filesDir, "teledrive_tdlib").apply { mkdirs() }.absolutePath
            val reqCls = Class.forName("org.drinkless.tdlib.TdApi\$SetTdlibParameters")
            val req = reqCls.getDeclaredConstructor().newInstance()
            setField(req, "useTestDc", false)
            setField(req, "databaseDirectory", dbDir)
            setField(req, "filesDirectory", dbDir)
            setField(req, "databaseEncryptionKey", keyBytes)
            setField(req, "useFileDatabase", true)
            setField(req, "useChatInfoDatabase", true)
            setField(req, "useMessageDatabase", true)
            setField(req, "useSecretChats", false)
            setField(req, "apiId", creds.first)
            setField(req, "apiHash", creds.second)
            setField(req, "systemLanguageCode", Locale.getDefault().language.ifBlank { "es" })
            setField(req, "deviceModel", Build.MODEL.ifBlank { "Android" })
            setField(req, "systemVersion", "Android ${Build.VERSION.RELEASE}")
            setField(req, "applicationVersion", "1.0")
            sendFireAndForget(req, TeleDriveBucket.AUTH) { keyBytes.fill(0) }
        } catch (t: Throwable) {
            keyBytes.fill(0)
            _status.value = _status.value.copy(
                authState = TdAuthState.ERROR,
                statusMessage = NetworkShield.scrubSensitiveTokens(t.message ?: "Error al configurar TDLib."),
            )
        }
    }

    private fun sendLegacyEncryptionKey() {
        val ctx = appContextRef ?: return
        val keyBytes = decodeDbKeyBytes(TeleDriveVault(ctx))
        try {
            val reqCls = Class.forName("org.drinkless.tdlib.TdApi\$CheckDatabaseEncryptionKey")
            val req = reqCls.getDeclaredConstructor().newInstance()
            setField(req, "encryptionKey", keyBytes)
            sendFireAndForget(req, TeleDriveBucket.AUTH) { keyBytes.fill(0) }
        } catch (_: Throwable) {
            keyBytes.fill(0)
        }
    }

    private fun decodeDbKeyBytes(vault: TeleDriveVault): ByteArray {
        val b64 = vault.ensureTdLibDbKeyExists()
        return runCatching { Base64.decode(b64, Base64.NO_WRAP) }.getOrElse { ByteArray(32) }
    }

    private fun sendFireAndForget(
        requestObj: Any,
        bucket: TeleDriveBucket,
        onComplete: () -> Unit = {},
    ) {
        val client = clientInstance ?: run {
            onComplete()
            return
        }
        val send = sendMethod ?: run {
            onComplete()
            return
        }
        val handlerCls = resultHandlerInterface ?: run {
            onComplete()
            return
        }
        val callback = Proxy.newProxyInstance(handlerCls.classLoader, arrayOf(handlerCls)) { _, m, args ->
            if (m.name == "onResult" && args != null && args.isNotEmpty()) {
                try {
                    val res = args[0]
                    if (res != null && res.javaClass.name == "org.drinkless.tdlib.TdApi\$Error") {
                        val msg = (getField(res, "message") as? String).orEmpty()
                        val clean = handleTdError(msg, bucket)
                        _status.value = _status.value.copy(statusMessage = clean)
                    }
                } finally {
                    onComplete()
                }
            }
            null
        }
        send.invoke(client, requestObj, callback)
    }

    private suspend fun sendTypedRequest(
        className: String,
        fields: Map<String, Any>,
        bucket: TeleDriveBucket,
    ): Result<Any> = suspendCancellableCoroutine { cont ->
        val client = clientInstance
        val send = sendMethod
        val handlerCls = resultHandlerInterface
        if (client == null || send == null || handlerCls == null) {
            cont.resume(Result.failure(IllegalStateException("Cliente TDLib no inicializado.")))
            return@suspendCancellableCoroutine
        }
        runCatching {
            val reqCls = Class.forName(className)
            val req = reqCls.getDeclaredConstructor().newInstance()
            fields.forEach { (k, v) -> setField(req, k, v) }
            val callback = Proxy.newProxyInstance(handlerCls.classLoader, arrayOf(handlerCls)) { _, m, args ->
                if (m.name == "onResult" && args != null && args.isNotEmpty() && cont.isActive) {
                    val res = args[0]
                    if (res == null) {
                        cont.resume(Result.failure(IllegalStateException("Respuesta vacía de TDLib.")))
                    } else if (res.javaClass.name == "org.drinkless.tdlib.TdApi\$Error") {
                        val msg = (getField(res, "message") as? String).orEmpty()
                        val clean = handleTdError(msg, bucket)
                        cont.resume(Result.failure(IllegalStateException(clean)))
                    } else {
                        cont.resume(Result.success(res))
                    }
                }
                null
            }
            send.invoke(client, req, callback)
        }.onFailure { err ->
            if (cont.isActive) {
                cont.resume(Result.failure(IllegalStateException(NetworkShield.scrubSensitiveTokens(err.message ?: "Error TDLib"))))
            }
        }
    }

    private fun handleTdError(rawMessage: String, bucket: TeleDriveBucket): String {
        val floodSec = TdLibFloodParser.parseFloodWaitSeconds(rawMessage)
        if (floodSec != null) {
            val pauseMs = TeleDriveRateLimiter.shared.recordFloodWait(bucket, floodSec)
            val pauseSec = (pauseMs + 999L) / 1000L
            val note = "Telegram pidió esperar (${floodSec}s). Pausa anti-baneo: ${pauseSec}s."
            _status.value = _status.value.copy(statusMessage = note)
            return note
        }
        return NetworkShield.scrubSensitiveTokens(rawMessage.ifBlank { "Error de Telegram" })
    }

    private fun getField(obj: Any, name: String): Any? {
        return runCatching { obj.javaClass.getField(name).get(obj) }.getOrNull()
    }

    private fun setField(obj: Any, name: String, value: Any) {
        runCatching { obj.javaClass.getField(name).set(obj, value) }
    }

    companion object {
        const val TELEGRAM_SERVICE_CHAT_ID = 777000L
        private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "mov", "webm", "avi", "m4v")
        val shared: TdLibClientManager by lazy { TdLibClientManager() }
    }
}
