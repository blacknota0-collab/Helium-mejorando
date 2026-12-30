package com.example.ui.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.example.data.model.AppSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val settingsWriteMutex = Mutex()

/**
 * Modular ViewModel extension functions for app settings, backups, and storage cleanup.
 */
fun ChatLocalViewModel.updateSettings(transform: (AppSettings) -> AppSettings) {
    _uiState.update { cur ->
        cur.copy(settings = transform(cur.settings))
    }
    // Serializa escrituras en IO para evitar condiciones de carrera al tocar toggles rápido.
    viewModelScope.launch(Dispatchers.IO) {
        settingsWriteMutex.withLock {
            runCatching { repo.updateSettings(_uiState.value.settings) }
        }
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
    viewModelScope.launch {
        withContext(Dispatchers.IO) {
            repo.setBackupFolder(uri.toString())
        }
        refreshSettings()
        emitToast("Carpeta de copias configurada")
    }
}

fun ChatLocalViewModel.triggerBackup(force: Boolean) {
    viewModelScope.launch {
        runCatching {
            withContext(Dispatchers.IO) {
                backupManager.createBackup(_uiState.value.settings, force)
            }
        }.onSuccess { result ->
            if (result != null) {
                if (force) emitToast(result)
                refreshBackupLogs()
            }
        }.onFailure { e ->
            if (e is CancellationException) throw e
            if (force) emitToast("Error al crear la copia: ${e.message}")
        }
    }
}

fun ChatLocalViewModel.restoreBackup(uri: Uri) {
    if (_uiState.value.isBusy || _uiState.value.imageStudio.isGenerating) {
        emitToast("Espera a que termine la tarea actual")
        return
    }
    viewModelScope.launch {
        _uiState.update {
            it.copy(
                isBusy = true,
                toolOverlay = ToolOverlay.Busy("Restaurando copia", "Verificando archivo ZIP…", false),
            )
        }
        try {
            withContext(Dispatchers.IO) {
                backupManager.restoreBackup(uri)
            }
            // Un restore puede haber tocado TODAS las categorías: refreshAll justificado.
            refreshAll()
            emitToast("Copia restaurada ✅")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emitToast("No se pudo restaurar: ${e.message}")
        } finally {
            _uiState.update { it.copy(isBusy = false, toolOverlay = null) }
        }
    }
}

fun ChatLocalViewModel.exportBackupZip(uri: Uri) {
    if (_uiState.value.isBusy || _uiState.value.imageStudio.isGenerating) {
        emitToast("Espera a que termine la tarea actual")
        return
    }
    viewModelScope.launch {
        _uiState.update {
            it.copy(
                isBusy = true,
                toolOverlay = ToolOverlay.Busy("Exportando copia", "Comprimiendo ZIP (máxima compresión)…", false),
            )
        }
        try {
            val count = withContext(Dispatchers.IO) {
                backupManager.exportBackupToUri(uri, _uiState.value.settings)
            }
            refreshBackupLogs()
            emitToast("Copia exportada ✅ ($count archivos)")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emitToast("No se pudo exportar la copia: ${e.message}")
        } finally {
            _uiState.update { it.copy(isBusy = false, toolOverlay = null) }
        }
    }
}

fun ChatLocalViewModel.cleanStorage() {
    if (_uiState.value.isBusy || _uiState.value.imageStudio.isGenerating) {
        emitToast("Espera a que termine la tarea actual")
        return
    }
    viewModelScope.launch {
        runCatching {
            withContext(Dispatchers.IO) {
                val r = repo.cleanStorage()
                r to repo.computeStorageStats()
            }
        }.onSuccess { (removed, stats) ->
            _uiState.update { it.copy(toolOverlay = ToolOverlay.StorageCleaner(stats)) }
            emitToast("Limpieza lista ($removed fotos/temporales eliminados)")
        }.onFailure { e ->
            if (e is CancellationException) throw e
            emitToast("No se pudo limpiar el almacenamiento: ${e.message}")
        }
    }
}
