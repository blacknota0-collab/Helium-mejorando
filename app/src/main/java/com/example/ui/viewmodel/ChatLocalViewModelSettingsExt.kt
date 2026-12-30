package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.example.data.model.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Modular ViewModel extension functions for app settings, backups, and storage cleanup.
 */
fun ChatLocalViewModel.updateSettings(transform: (AppSettings) -> AppSettings) {
    val updated = transform(_uiState.value.settings)
    _uiState.update { it.copy(settings = updated) }
    // Persistencia en IO: evita bloquear el hilo principal al tocar toggles.
    viewModelScope.launch(Dispatchers.IO) {
        runCatching { repo.updateSettings(updated) }
    }
}

fun ChatLocalViewModel.setBackupFolder(uri: Uri) {
    val cr = getApplication<Application>().contentResolver
    runCatching {
        cr.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
    }
    repo.setBackupFolder(uri.toString())
    refreshSettings()
    emitToast("Carpeta de copias configurada")
}

fun ChatLocalViewModel.triggerBackup(force: Boolean) {
    viewModelScope.launch {
        val result = backupManager.createBackup(_uiState.value.settings, force)
        if (result != null) {
            if (force) emitToast(result)
            refreshBackupLogs()
        }
    }
}

fun ChatLocalViewModel.restoreBackup(uri: Uri) {
    viewModelScope.launch {
        _uiState.update {
            it.copy(
                isBusy = true,
                toolOverlay = ToolOverlay.Busy("Restaurando copia", "Verificando archivo ZIP…", false),
            )
        }
        try {
            backupManager.restoreBackup(uri)
            // Un restore puede haber tocado TODAS las categorías: refreshAll justificado.
            refreshAll()
            emitToast("Copia restaurada ✅")
        } catch (e: Exception) {
            emitToast("No se pudo restaurar: ${e.message}")
        } finally {
            _uiState.update { it.copy(isBusy = false, toolOverlay = null) }
        }
    }
}

fun ChatLocalViewModel.exportBackupZip(uri: Uri) {
    viewModelScope.launch {
        _uiState.update {
            it.copy(
                isBusy = true,
                toolOverlay = ToolOverlay.Busy("Exportando copia", "Comprimiendo ZIP (máxima compresión)…", false),
            )
        }
        try {
            val count = backupManager.exportBackupToUri(uri, _uiState.value.settings)
            refreshBackupLogs()
            emitToast("Copia exportada ✅ ($count archivos)")
        } catch (e: Exception) {
            emitToast("No se pudo exportar la copia: ${e.message}")
        } finally {
            _uiState.update { it.copy(isBusy = false, toolOverlay = null) }
        }
    }
}

fun ChatLocalViewModel.cleanStorage() {
    viewModelScope.launch {
        val (removed, stats) = withContext(Dispatchers.IO) {
            val r = repo.cleanStorage()
            r to repo.computeStorageStats()
        }
        _uiState.update { it.copy(toolOverlay = ToolOverlay.StorageCleaner(stats)) }
        emitToast("Limpieza lista ($removed fotos/temporales eliminados)")
    }
}
