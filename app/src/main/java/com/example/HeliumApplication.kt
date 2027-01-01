package com.example

import android.app.Application
import androidx.work.Configuration
import com.example.data.ai.LocalInferenceEngine
import com.example.data.model.ModelSlot
import com.example.data.repository.LocalStoreRepository
import com.example.data.teledrive.TdAuthState
import com.example.data.teledrive.TdLibClientManager
import com.example.data.teledrive.TeleDriveUploadJobEntity
import com.example.data.teledrive.TeleDriveUploadStatus
import com.example.data.teledrive.db.DriveDao
import com.example.data.teledrive.db.DriveDatabase
import com.example.data.teledrive.db.RoomChatHistoryRepository
import com.example.data.teledrive.sync.DriveSyncRepository
import com.example.data.teledrive.sync.FloodWaitException
import com.example.data.teledrive.sync.RemoteUploadRef
import com.example.data.teledrive.sync.TdLibChannelUploader
import com.example.data.teledrive.sync.UploadWorker
import com.example.data.teledrive.sync.UploadWorkerFactory
import com.example.ui.viewmodel.ChatHistoryRepository
import com.example.ui.viewmodel.EcosystemChatMessage
import com.example.ui.viewmodel.LocalLlmEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import java.io.File

class HeliumApplication : Application(), Configuration.Provider {

    val driveDatabase: DriveDatabase by lazy {
        DriveDatabase.getInstance(this)
    }

    val driveDao: DriveDao by lazy {
        driveDatabase.driveDao()
    }

    val tdLibUploader: TdLibChannelUploader by lazy {
        object : TdLibChannelUploader {
            override suspend fun uploadFile(
                localFile: File,
                fileName: String,
                mimeType: String,
                targetFolderName: String,
                captionMeta: String?,
            ): RemoteUploadRef {
                val manager = TdLibClientManager.shared
                val snapshot = manager.status.value
                if (snapshot.authState != TdAuthState.READY) {
                    throw IllegalStateException("Inicia sesión en TeleDrive para completar la subida.")
                }
                val targetChatId = snapshot.selectedFolderChatId
                if (targetChatId == 0L || targetChatId == TdLibClientManager.TELEGRAM_SERVICE_CHAT_ID) {
                    throw IllegalStateException("Selecciona un canal o 'Mensajes guardados' en TeleDrive.")
                }
                val job = TeleDriveUploadJobEntity(
                    targetChatId = targetChatId,
                    targetFolderPath = targetFolderName,
                    displayName = fileName,
                    localStagingPath = localFile.absolutePath,
                    mimeType = mimeType,
                    sizeBytes = localFile.length(),
                    sha256 = "",
                    status = TeleDriveUploadStatus.UPLOADING.name,
                )
                val res = manager.uploadStagedFile(
                    context = applicationContext,
                    job = job,
                    targetChatId = targetChatId,
                    onProgress = {},
                )
                if (res.isFailure) {
                    val err = res.exceptionOrNull() ?: IllegalStateException("No se pudo subir a TeleDrive.")
                    val floodSec = UploadWorker.parseFloodWaitSeconds(err.message)
                    if (floodSec != null) {
                        throw FloodWaitException(floodSec, err.message ?: "FLOOD_WAIT_$floodSec")
                    }
                    throw err
                }
                return RemoteUploadRef(
                    messageId = System.currentTimeMillis(),
                    captionMeta = captionMeta,
                    chunkIdsCsv = null,
                )
            }
        }
    }

    val uploadWorkerFactory: UploadWorkerFactory by lazy {
        UploadWorkerFactory(driveDao = driveDao, uploader = tdLibUploader)
    }

    val driveSyncRepository: DriveSyncRepository by lazy {
        DriveSyncRepository(
            context = applicationContext,
            driveDao = driveDao,
            uploader = tdLibUploader,
        )
    }

    private val sharedInferenceEngine: LocalInferenceEngine by lazy {
        val repo = LocalStoreRepository(applicationContext)
        LocalInferenceEngine(
            context = applicationContext,
            fastModelFile = repo.fastModelFile,
            proModelFile = repo.proModelFile,
            cacheDir = repo.cacheDir,
        )
    }

    val localLlmEngine: LocalLlmEngine by lazy {
        object : LocalLlmEngine {
            override suspend fun generateResponse(
                prompt: String,
                history: List<EcosystemChatMessage>,
            ): String {
                val slot = resolveAvailableSlot()
                return sharedInferenceEngine.runSingleTurn(
                    slot = slot,
                    maxTokens = 2048,
                    prompt = buildContextualPrompt(prompt, history),
                    systemInstruction = DEFAULT_SYSTEM_PROMPT,
                    temperature = 0.4,
                    onChunk = {},
                )
            }

            override fun streamResponse(
                prompt: String,
                history: List<EcosystemChatMessage>,
            ): Flow<String> = callbackFlow {
                val slot = try {
                    resolveAvailableSlot()
                } catch (t: Throwable) {
                    close(t)
                    return@callbackFlow
                }
                val job = launch {
                    var emittedLength = 0
                    try {
                        sharedInferenceEngine.runSingleTurn(
                            slot = slot,
                            maxTokens = 2048,
                            prompt = buildContextualPrompt(prompt, history),
                            systemInstruction = DEFAULT_SYSTEM_PROMPT,
                            temperature = 0.4,
                            onChunk = { accumulated ->
                                if (accumulated.length > emittedLength) {
                                    val delta = accumulated.substring(emittedLength)
                                    emittedLength = accumulated.length
                                    trySend(delta)
                                }
                            },
                        )
                        close()
                    } catch (ce: CancellationException) {
                        sharedInferenceEngine.cancelActive()
                        close(ce)
                    } catch (t: Throwable) {
                        close(t)
                    }
                }
                awaitClose {
                    sharedInferenceEngine.cancelActive()
                    job.cancel()
                }
            }

            private fun resolveAvailableSlot(): ModelSlot = when {
                sharedInferenceEngine.isFastPresent -> ModelSlot.FAST
                sharedInferenceEngine.isProPresent -> ModelSlot.PRO
                else -> throw IllegalStateException(
                    "No hay ningún modelo local (.litertlm) instalado. Ve a Perfil → Modelos para descargarlo o elegir un archivo.",
                )
            }

            private fun buildContextualPrompt(
                prompt: String,
                history: List<EcosystemChatMessage>,
            ): String {
                if (history.isEmpty()) return prompt
                return buildString {
                    appendLine("Contexto previo breve:")
                    history.takeLast(6).forEach { msg ->
                        appendLine("${msg.role.name}: ${msg.text.take(600)}")
                    }
                    appendLine()
                    appendLine(prompt)
                }
            }
        }
    }

    val chatHistoryRepository: ChatHistoryRepository by lazy {
        RoomChatHistoryRepository(driveDatabase.chatMessageDao())
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(uploadWorkerFactory)
            .build()

    companion object {
        private const val DEFAULT_SYSTEM_PROMPT =
            "Eres un asistente local útil y preciso ejecutado en el dispositivo. Responde siempre en español claro."
    }
}
