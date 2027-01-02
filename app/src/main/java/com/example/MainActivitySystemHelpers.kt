package com.example

import com.example.ui.viewmodel.*
import com.example.ui.viewmodel.openNotes
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.content.FileProvider
import androidx.core.content.edit
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.security.AppSecurityGuard
import com.example.data.security.NetworkShield
import com.example.data.util.DeviceCapabilityHelper
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.MainTab
import com.example.ui.viewmodel.UiEvent
import com.example.ui.viewmodel.openFileManager

/**
 * Native Android system helpers extracted from [MainActivity]:
 * Coil RAM-aware setup, incoming Intent routing, dynamic shortcuts,
 * UI event dispatch, and completion notifications.
 */
internal fun ComponentActivity.configureLowRamImageLoader() {
    val safeNetworkClient = NetworkShield.createSafeImageClient()
    val nativeProfile = DeviceCapabilityHelper.inspect(this)
    val ramBudgetBytes = (nativeProfile.coilMemoryBudgetMb * 1024L * 1024L).toInt()

    val loader = ImageLoader.Builder(this)
        .okHttpClient(safeNetworkClient)
        .memoryCache {
            MemoryCache.Builder(this)
                .maxSizeBytes(ramBudgetBytes)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(cacheDir.resolve("image_cache"))
                .maxSizeBytes(32L * 1024 * 1024)
                .build()
        }
        .allowRgb565(true)
        .crossfade(false)
        .respectCacheHeaders(false)
        .build()
    Coil.setImageLoader(loader)
}

internal fun ComponentActivity.dispatchUiEvent(
    event: UiEvent,
    viewModel: ChatLocalViewModel,
    onRequestVoice: () -> Unit,
) {
    when (event) {
        is UiEvent.Toast -> Toast.makeText(this, event.message, Toast.LENGTH_SHORT).show()
        is UiEvent.ShareText -> {
            startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, event.text),
                    "Compartir",
                ),
            )
        }
        is UiEvent.ShareImage -> {
            runCatching {
                val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", event.file)
                val mime = if (event.file.extension.equals("webp", true)) "image/webp" else "image/png"
                val send = Intent(Intent.ACTION_SEND)
                    .setType(mime)
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .putExtra(Intent.EXTRA_TEXT, event.text)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                startActivity(Intent.createChooser(send, "Compartir imagen"))
            }.onFailure {
                Toast.makeText(this, "No se pudo compartir la imagen", Toast.LENGTH_SHORT).show()
            }
        }
        is UiEvent.OpenLocalDream -> {
            val intent = packageManager.getLaunchIntentForPackage(event.packageName)
            if (intent == null) {
                Toast.makeText(this, "No encontré Local Dream instalado", Toast.LENGTH_LONG).show()
            } else {
                startActivity(intent)
            }
        }
        is UiEvent.NotifyFinished -> {
            if (viewModel.isAppVisible) {
                if (viewModel.uiState.value.openContact?.name != event.contactName) {
                    val msg = when {
                        !event.success -> "Hubo un error"
                        event.stopped -> "Respuesta detenida"
                        else -> "Respuesta lista"
                    }
                    Toast.makeText(this, "${event.contactName}: $msg", Toast.LENGTH_SHORT).show()
                }
            } else {
                postCompletionNotification(event.contactName, event.success, event.stopped)
            }
        }
        UiEvent.RequestVoiceInput -> onRequestVoice()
    }
}

internal fun ComponentActivity.handleIncomingIntent(
    intent: Intent?,
    viewModel: ChatLocalViewModel,
) {
    if (intent == null) return
    if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return

    when (intent.action) {
        "atajo.nota" -> {
            intent.action = Intent.ACTION_MAIN
            viewModel.openNotes()
        }
        "atajo.quiz" -> {
            intent.action = Intent.ACTION_MAIN
            runCatching { getSystemService(ShortcutManager::class.java)?.reportShortcutUsed("quiz") }
            viewModel.selectTab(MainTab.TOOLS)
        }
        "atajo.nuevo" -> {
            intent.action = Intent.ACTION_MAIN
            runCatching { getSystemService(ShortcutManager::class.java)?.reportShortcutUsed("nuevo") }
            viewModel.uiState.value.contacts.firstOrNull { !it.isGroup }?.let { viewModel.openChat(it) }
        }
        "atajo.estudio" -> {
            intent.action = Intent.ACTION_MAIN
            viewModel.openImageStudio()
        }
        "atajo.archivos" -> {
            intent.action = Intent.ACTION_MAIN
            viewModel.openFileManager()
        }
        Intent.ACTION_SEND -> {
            @Suppress("DEPRECATION")
            val rawUri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            val uri = rawUri?.takeIf {
                it.scheme.equals("content", ignoreCase = true) &&
                    !AppSecurityGuard.isOwnFileProviderUri(this, it)
            }
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.take(100_000)
            when {
                uri != null && intent.type?.startsWith("image/") == true -> viewModel.scanImageForText(uri)
                uri != null -> viewModel.importDocumentUri(uri)
                !text.isNullOrBlank() -> viewModel.handleIncomingSharedText(text)
            }
        }
    }
}

/** Arrastrar y soltar desde otra app (DeX / multiventana): reutiliza la ruta de "Compartir". */
internal fun ComponentActivity.handleDrop(event: android.view.DragEvent, viewModel: ChatLocalViewModel): Boolean {
    if (event.localState != null) return false
    if (event.action != android.view.DragEvent.ACTION_DROP) return true
    val item = event.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0) ?: return false
    requestDragAndDropPermissions(event)
    val send = Intent(Intent.ACTION_SEND)
    val uri = item.uri
    if (uri != null) {
        send.type = contentResolver.getType(uri)
        send.putExtra(Intent.EXTRA_STREAM, uri)
    } else {
        send.putExtra(Intent.EXTRA_TEXT, item.coerceToText(this).toString())
    }
    handleIncomingIntent(send, viewModel)
    return true
}

internal fun ComponentActivity.registerDynamicShortcuts() {
    val sp = getSharedPreferences("chatlocal_boot", Context.MODE_PRIVATE)
    if (sp.getBoolean("shortcuts_registered", false)) return
    runCatching {
        val sm = getSystemService(ShortcutManager::class.java) ?: return@runCatching
        fun buildShortcut(id: String, label: String) = ShortcutInfo.Builder(this, id)
            .setShortLabel(label)
            .setIcon(Icon.createWithResource(this, R.mipmap.ic_launcher))
            .setIntent(Intent(this, MainActivity::class.java).setAction("atajo.$id"))
            .build()
        sm.dynamicShortcuts = listOf(
            buildShortcut("nuevo", "Nuevo mensaje"),
            buildShortcut("quiz", "Cuestionario"),
        )
        sp.edit { putBoolean("shortcuts_registered", true) }
    }
}

internal fun ComponentActivity.postCompletionNotification(
    contactName: String,
    success: Boolean,
    stopped: Boolean,
) {
    val manager = getSystemService(NotificationManager::class.java) ?: return
    manager.createNotificationChannel(
        NotificationChannel("r", "Respuestas", NotificationManager.IMPORTANCE_DEFAULT),
    )
    val openPending = PendingIntent.getActivity(
        this,
        10,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE,
    )
    val msg = when {
        !success -> "Hubo un error"
        stopped -> "Respuesta detenida"
        else -> "Respuesta lista"
    }
    manager.notify(
        1,
        Notification.Builder(this, "r")
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(contactName)
            .setContentText(msg)
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .build(),
    )
}
