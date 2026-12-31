package com.example.data.teledrive

import android.content.Context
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

    private data class UploadTracker(
        val deferred: CompletableDeferred<Result<Unit>>,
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

    fun selectFolder(chatId: Long, title: String) {
        _status.value = _status.value.copy(
            selectedFolderChatId = chatId,
            selectedFolderTitle = title,
        )
    }

    /** Loads Telegram chats via GetChats + GetChat respecting TeleDriveRateLimiter and caches them in Room. */
    suspend fun loadChatsAndCacheFolders(context: Context): Result<List<TeleDriveFolderEntity>> =
        withContext(Dispatchers.IO) {
            if (_status.value.authState != TdAuthState.READY) {
                return@withContext Result.failure(IllegalStateException("Inicia sesión en Telegram primero."))
            }
            val gate = TeleDriveRateLimiter.shared.tryAcquire(TeleDriveBucket.CHAT_LIST)
            if (!gate.allowed) {
                return@withContext Result.failure(IllegalStateException(gate.reason))
            }

            val chatsObj = sendTypedRequest(
                "org.drinkless.tdlib.TdApi\$GetChats",
                mapOf("limit" to 40),
                TeleDriveBucket.CHAT_LIST,
            ).getOrElse { return@withContext Result.failure(it) }

            val chatIds = (getField(chatsObj, "chatIds") as? LongArray)?.take(25) ?: emptyList()
            val folders = mutableListOf<TeleDriveFolderEntity>()
            val now = System.currentTimeMillis()
            for (chatId in chatIds) {
                val chatRes = sendTypedRequest(
                    "org.drinkless.tdlib.TdApi\$GetChat",
                    mapOf("chatId" to chatId),
                    TeleDriveBucket.CHAT_LIST,
                ).getOrNull() ?: continue
                val title = (getField(chatRes, "title") as? String)?.trim().orEmpty()
                if (title.isNotEmpty()) {
                    folders += TeleDriveFolderEntity(
                        chatId = chatId,
                        title = title.take(120),
                        isPrivate = true,
                        lastSyncedAtMs = now,
                    )
                }
            }

            val dao = TeleDriveDatabase.getInstance(context.applicationContext).teleDriveDao()
            if (folders.isNotEmpty()) dao.upsertFolders(folders)
            _status.value = _status.value.copy(lastSyncedFoldersCount = folders.size)
            Result.success(folders)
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
        val file = File(job.localStagingPath)
        if (!file.exists()) {
            return@withContext Result.failure(IllegalStateException("El archivo temporal ya no existe."))
        }

        val gate = TeleDriveRateLimiter.shared.tryAcquire(TeleDriveBucket.UPLOAD_SEND)
        if (!gate.allowed) {
            return@withContext Result.failure(IllegalStateException(gate.reason))
        }

        val contentObj = buildInputMessageContent(file.absolutePath, job)
            ?: return@withContext Result.failure(IllegalStateException("No se pudo construir el mensaje TDLib."))

        val waiter = CompletableDeferred<Result<Unit>>()
        activeUploadWaiters[file.absolutePath] = UploadTracker(waiter, onProgress)

        val sendRes = sendTypedRequest(
            "org.drinkless.tdlib.TdApi\$SendMessage",
            mapOf(
                "chatId" to targetChatId,
                "inputMessageContent" to contentObj,
            ),
            TeleDriveBucket.UPLOAD_SEND,
        )
        if (sendRes.isFailure) {
            activeUploadWaiters.remove(file.absolutePath)
            return@withContext Result.failure(sendRes.exceptionOrNull()!!)
        }

        val uploadResult = waiter.await()
        activeUploadWaiters.remove(file.absolutePath)
        if (uploadResult.isSuccess) {
            TeleDriveFileStager.deleteStagedFileSafely(context.applicationContext, file.absolutePath)
        }
        uploadResult
    }

    private fun buildInputMessageContent(localPath: String, job: TeleDriveUploadJobEntity): Any? {
        return runCatching {
            val inputLocalCls = Class.forName("org.drinkless.tdlib.TdApi\$InputFileLocal")
            val inputLocal = inputLocalCls.getConstructor(String::class.java).newInstance(localPath)

            if (job.mimeType.startsWith("video/", ignoreCase = true)) {
                val vidCls = Class.forName("org.drinkless.tdlib.TdApi\$InputMessageVideo")
                val vid = vidCls.getDeclaredConstructor().newInstance()
                setField(vid, "video", inputLocal)
                setField(vid, "supportsStreaming", true)
                vid
            } else {
                val docCls = Class.forName("org.drinkless.tdlib.TdApi\$InputMessageDocument")
                val doc = docCls.getDeclaredConstructor().newInstance()
                setField(doc, "document", inputLocal)
                doc
            }
        }.getOrNull()
    }

    private fun handleUpdate(obj: Any?) {
        if (obj == null) return
        when (obj.javaClass.name) {
            "org.drinkless.tdlib.TdApi\$UpdateAuthorizationState" -> {
                val stateObj = getField(obj, "authorizationState") ?: return
                handleAuthStateChange(stateObj)
            }
            "org.drinkless.tdlib.TdApi\$UpdateFile" -> {
                val fileObj = getField(obj, "file") ?: return
                handleFileProgress(fileObj)
            }
        }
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
        val localPath = getField(local, "path") as? String ?: return
        val tracker = activeUploadWaiters[localPath] ?: return

        val uploadedSize = (getField(remote, "uploadedSize") as? Long) ?: 0L
        val totalSize = ((getField(fileObj, "expectedSize") as? Long) ?: 0L)
            .takeIf { it > 0L } ?: ((getField(fileObj, "size") as? Long) ?: 0L)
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
        val shared: TdLibClientManager by lazy { TdLibClientManager() }
    }
}
