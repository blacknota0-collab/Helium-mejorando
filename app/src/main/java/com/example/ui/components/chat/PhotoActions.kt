package com.example.ui.components.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File
import java.util.concurrent.Executors

// Pool compartido para guardar en galería (evita crear thread por cada operación)
private val galleryExecutor = Executors.newSingleThreadExecutor { r ->
    Thread(r, "photo-save").apply { isDaemon = true }
}

@Composable
fun PhotoActionsDialog(
    file: File,
    onView: () -> Unit,
    onDismiss: () -> Unit,
    onAsk: (() -> Unit)? = null,
    onConceptMap: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Imagen") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                PhotoAction("Ver en pantalla completa", onDismiss, onView)
                PhotoAction("Copiar", onDismiss) { copyImage(context, file) }
                PhotoAction("Compartir", onDismiss) { shareImage(context, file) }
                PhotoAction("Guardar en galería", onDismiss) { saveToGallery(context, file) }
                onAsk?.let { PhotoAction("Preguntar de nuevo sobre la foto", onDismiss, it) }
                onConceptMap?.let { PhotoAction("Crear mapa conceptual", onDismiss, it) }
                onDelete?.let { PhotoAction("Borrar mensaje y foto", onDismiss, it) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

@Composable
private fun PhotoAction(label: String, onDismiss: () -> Unit, action: () -> Unit) {
    TextButton(
        onClick = {
            onDismiss()
            action()
        },
        modifier = Modifier.fillMaxWidth(),
    ) { Text(label, modifier = Modifier.fillMaxWidth()) }
}

private fun mimeOf(file: File): String = when (file.extension.lowercase()) {
    "png" -> "image/png"
    "jpg", "jpeg" -> "image/jpeg"
    else -> "image/webp"
}

private fun uriOf(context: Context, file: File): Uri =
    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

private fun toast(context: Context, message: String) {
    Handler(Looper.getMainLooper()).post {
        Toast.makeText(context.applicationContext, message, Toast.LENGTH_SHORT).show()
    }
}

private fun copyImage(context: Context, file: File) {
    runCatching {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newUri(context.contentResolver, "Imagen", uriOf(context, file)))
    }.onSuccess { toast(context, "Imagen copiada") }
        .onFailure { toast(context, "No se pudo copiar la imagen") }
}

private fun shareImage(context: Context, file: File) {
    runCatching {
        val uri = uriOf(context, file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeOf(file)
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, "Imagen", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Compartir imagen"))
    }.onFailure { toast(context, "No se pudo compartir la imagen") }
}

private fun saveToGallery(context: Context, file: File) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
        toast(context, "En este Android usa Compartir")
        return
    }
    val app = context.applicationContext
    galleryExecutor.execute {
        var target: Uri? = null
        runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "ChatLocal_${System.currentTimeMillis()}.${file.extension}")
                put(MediaStore.Images.Media.MIME_TYPE, mimeOf(file))
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/ChatLocal")
            }
            val uri = app.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Sin destino")
            target = uri
            val output = app.contentResolver.openOutputStream(uri) ?: error("Sin acceso")
            output.use { out -> file.inputStream().use { it.copyTo(out, 64 * 1024) } }
        }.onSuccess { toast(app, "Guardada en Imágenes/ChatLocal") }
            .onFailure {
                target?.let { uri -> runCatching { app.contentResolver.delete(uri, null, null) } }
                toast(app, "No se pudo guardar la imagen")
            }
    }
}