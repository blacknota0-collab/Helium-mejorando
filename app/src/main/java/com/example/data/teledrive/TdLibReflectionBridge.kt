package com.example.data.teledrive

import android.media.MediaMetadataRetriever
import java.util.Locale

/**
 * Isolated reflection helpers for building and reading TDLib `TdApi` objects
 * without a compile-time dependency on `app/libs/tdlib.aar`.
 */
internal object TdLibReflectionBridge {

    private val videoExtensions = setOf("mp4", "mkv", "mov", "webm", "avi", "m4v")

    fun extractFileIdFromMessage(messageObj: Any): Int {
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

    fun buildInputMessageContent(localPath: String, job: TeleDriveUploadJobEntity): Result<Any> {
        return runCatching {
            val inputLocalCls = Class.forName("org.drinkless.tdlib.TdApi\$InputFileLocal")
            val inputLocal = inputLocalCls.getConstructor(String::class.java).newInstance(localPath)
            val captionText = TeleDrivePaths.buildUploadCaption(job.targetFolderPath, job.displayName)
            val captionObj = if (captionText.isNotBlank()) buildFormattedText(captionText) else null
            val isVideo = job.mimeType.startsWith("video/", ignoreCase = true) ||
                localPath.substringAfterLast('.', "").lowercase(Locale.ROOT) in videoExtensions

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

    fun getField(obj: Any, name: String): Any? {
        return runCatching { obj.javaClass.getField(name).get(obj) }.getOrNull()
    }

    fun setField(obj: Any, name: String, value: Any) {
        runCatching { obj.javaClass.getField(name).set(obj, value) }
    }
}
