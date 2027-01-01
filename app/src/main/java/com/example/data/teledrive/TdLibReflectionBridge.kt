package com.example.data.teledrive

import android.media.MediaMetadataRetriever

/**
 * Isolated reflection helpers for building and reading TDLib `TdApi` objects
 * without a compile-time dependency on `app/libs/tdlib.aar`.
 * Supports lossless Document mode for all formats and automatic fallback for videos.
 */
internal object TdLibReflectionBridge {

    fun extractFileIdFromMessage(messageObj: Any): Int {
        val content = getField(messageObj, "content") ?: return 0
        val fileObj = when (content.javaClass.name) {
            "org.drinkless.tdlib.TdApi\$MessageDocument" ->
                getField(content, "document")?.let { getField(it, "document") }
            "org.drinkless.tdlib.TdApi\$MessageVideo" ->
                getField(content, "video")?.let { getField(it, "video") }
            "org.drinkless.tdlib.TdApi\$MessageAudio" ->
                getField(content, "audio")?.let { getField(it, "audio") }
            "org.drinkless.tdlib.TdApi\$MessageAnimation" ->
                getField(content, "animation")?.let { getField(it, "animation") }
            "org.drinkless.tdlib.TdApi\$MessageVoiceNote" ->
                getField(content, "voiceNote")?.let { getField(it, "voice") }
            "org.drinkless.tdlib.TdApi\$MessagePhoto" -> {
                val photo = getField(content, "photo")
                val sizes = photo?.let { getField(it, "sizes") as? Array<*> }
                val best = sizes?.filterNotNull()?.maxByOrNull { s ->
                    ((getField(s, "width") as? Int) ?: 0) * ((getField(s, "height") as? Int) ?: 0)
                }
                best?.let { getField(it, "photo") }
            }
            else -> null
        } ?: return 0
        return (getField(fileObj, "id") as? Int) ?: 0
    }

    /**
     * Builds the TDLib `InputMessageContent` for [localPath].
     * When [forceAsDocument] is true (or video metadata is unavailable / reflection fails on `InputMessageVideo`),
     * sends the file lossless via `InputMessageDocument` with `disableContentTypeDetection = true`.
     */
    fun buildInputMessageContent(
        localPath: String,
        job: TeleDriveUploadJobEntity,
        forceAsDocument: Boolean = false,
    ): Result<Any> {
        val isVideo = TeleDriveMimeCatalog.isVideo(job.displayName.ifBlank { localPath }, job.mimeType)
        if (!forceAsDocument && isVideo) {
            val videoRes = buildInputMessageVideo(localPath, job)
            if (videoRes.isSuccess) return videoRes
            // Automatic lossless fallback when TDLib schema differs or metadata fails on HEVC/HDR MP4s.
        }
        return buildInputMessageDocument(localPath, job)
    }

    fun buildInputMessageDocument(localPath: String, job: TeleDriveUploadJobEntity): Result<Any> {
        return runCatching {
            val inputLocal = newInputFileLocal(localPath)
            val captionObj = buildCaption(job)
            val docCls = Class.forName("org.drinkless.tdlib.TdApi\$InputMessageDocument")
            val doc = instantiateStruct(docCls)
            val docField = docCls.getField("document")
            if (docField.type.isAssignableFrom(inputLocal.javaClass)) {
                docField.set(doc, inputLocal)
            } else {
                val wrapper = buildInputMediaWrapper(
                    wrapperCls = docField.type,
                    inputLocal = inputLocal,
                    preferredFileField = "document",
                )
                setField(wrapper, "disableContentTypeDetection", true)
                docField.set(doc, wrapper)
            }
            // Preserve original format & quality for .mp4, .jpg, .png, .mp3, .zip, .rar, .docx, .kt, .txt, etc.
            setField(doc, "disableContentTypeDetection", true)
            if (captionObj != null) setField(doc, "caption", captionObj)
            check(docField.get(doc) != null) { "No se pudo adjuntar el documento (${docField.type.simpleName})." }
            doc
        }
    }

    private fun buildInputMessageVideo(localPath: String, job: TeleDriveUploadJobEntity): Result<Any> {
        return runCatching {
            val (vWidth, vHeight, vDurSec) = readVideoMetadata(localPath)
            require(vWidth > 0 && vHeight > 0) {
                "Metadatos de video incompletos; usando modo Documento sin pérdida."
            }
            val inputLocal = newInputFileLocal(localPath)
            val captionObj = buildCaption(job)
            val vidCls = Class.forName("org.drinkless.tdlib.TdApi\$InputMessageVideo")
            val vid = instantiateStruct(vidCls)
            val videoField = vidCls.getField("video")
            if (videoField.type.isAssignableFrom(inputLocal.javaClass)) {
                videoField.set(vid, inputLocal)
            } else {
                val wrapper = buildInputMediaWrapper(
                    wrapperCls = videoField.type,
                    inputLocal = inputLocal,
                    preferredFileField = "video",
                )
                setField(wrapper, "width", vWidth)
                setField(wrapper, "height", vHeight)
                if (vDurSec > 0) setField(wrapper, "duration", vDurSec)
                setField(wrapper, "supportsStreaming", true)
                setField(wrapper, "addedStickerFileIds", IntArray(0))
                videoField.set(vid, wrapper)
            }
            setField(vid, "width", vWidth)
            setField(vid, "height", vHeight)
            if (vDurSec > 0) setField(vid, "duration", vDurSec)
            setField(vid, "supportsStreaming", true)
            setField(vid, "addedStickerFileIds", IntArray(0))
            if (captionObj != null) setField(vid, "caption", captionObj)
            check(videoField.get(vid) != null) { "No se pudo adjuntar el video (${videoField.type.simpleName})." }
            vid
        }
    }

    private fun newInputFileLocal(localPath: String): Any {
        val inputLocalCls = Class.forName("org.drinkless.tdlib.TdApi\$InputFileLocal")
        return inputLocalCls.getConstructor(String::class.java).newInstance(localPath)
    }

    private fun buildCaption(job: TeleDriveUploadJobEntity): Any? {
        val captionText = TeleDrivePaths.buildUploadCaption(job.targetFolderPath, job.displayName)
        return if (captionText.isNotBlank()) buildFormattedText(captionText) else null
    }

    private fun instantiateStruct(cls: Class<*>): Any {
        runCatching { return cls.getDeclaredConstructor().newInstance() }
        val fallbackCtor = cls.declaredConstructors.minByOrNull { it.parameterTypes.size }
            ?: error("No hay constructor disponible en ${cls.simpleName}.")
        fallbackCtor.isAccessible = true
        val args = fallbackCtor.parameterTypes.map { type ->
            when (type) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                Double::class.javaPrimitiveType -> 0.0
                Float::class.javaPrimitiveType -> 0f
                IntArray::class.java -> IntArray(0)
                String::class.java -> ""
                else -> null
            }
        }.toTypedArray()
        return fallbackCtor.newInstance(*args)
    }

    private fun buildInputMediaWrapper(
        wrapperCls: Class<*>,
        inputLocal: Any,
        preferredFileField: String,
    ): Any {
        val wrapper = instantiateStruct(wrapperCls)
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
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val (width, height) = if (rotation == 90 || rotation == 270) rawH to rawW else rawW to rawH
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
            val ft = instantiateStruct(ftCls)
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
