package com.example.ui.viewmodel

import com.example.data.model.FavoriteItem
import kotlinx.coroutines.flow.update

// ---------- Notes ----------

fun ChatLocalViewModel.openNotes(tag: String = "") {
    _uiState.update { it.copy(toolOverlay = ToolOverlay.NotesList(repo.loadNotes(), tag)) }
}

fun ChatLocalViewModel.addOrUpdateNote(index: Int, text: String) {
    val clean = text.trim()
    if (clean.isEmpty()) return
    val notes = repo.loadNotes().toMutableList()
    if (index in notes.indices) notes[index] = clean else notes.add(clean)
    repo.saveNotes(notes)
    val activeTag = (_uiState.value.toolOverlay as? ToolOverlay.NotesList)?.activeTag.orEmpty()
    _uiState.update { it.copy(toolOverlay = ToolOverlay.NotesList(notes, activeTag)) }
}

fun ChatLocalViewModel.deleteNote(index: Int) {
    val notes = repo.loadNotes().filterIndexed { i, _ -> i != index }
    repo.saveNotes(notes)
    val activeTag = (_uiState.value.toolOverlay as? ToolOverlay.NotesList)?.activeTag.orEmpty()
    _uiState.update { it.copy(toolOverlay = ToolOverlay.NotesList(notes, activeTag)) }
}

fun ChatLocalViewModel.saveTextAsDocument(text: String) {
    repo.saveDocument("Texto_${System.currentTimeMillis() / 1000}.txt", text)
    emitToast("Guardado en Biblioteca")
    refreshDocs()
}

fun ChatLocalViewModel.saveTextAsNote(text: String) {
    val updated = repo.loadNotes() + text.trim()
    repo.saveNotes(updated)
    emitToast("Guardado en Notas")
}
// ---------- Favorites ----------

fun ChatLocalViewModel.addFavorite(text: String, contactName: String) {
    val updated = repo.loadFavorites() + FavoriteItem(text, contactName, System.currentTimeMillis())
    repo.saveFavorites(updated)
    emitToast("Guardado en Favoritos ⭐")
    _uiState.update { it.copy(favoritesCount = updated.size) }
}

fun ChatLocalViewModel.openFavorites(query: String = "") {
    _uiState.update { it.copy(toolOverlay = ToolOverlay.FavoritesList(repo.loadFavorites(), query)) }
}

fun ChatLocalViewModel.updateFavoriteTag(item: FavoriteItem, tag: String) {
    val cleanTag = tag.trim().removePrefix("#").replace(' ', '_').lowercase()
    val updated = repo.loadFavorites().map {
        if (it.timestamp == item.timestamp && it.text == item.text) {
            it.copy(tag = if (cleanTag.isEmpty()) "" else "#$cleanTag")
        } else it
    }
    repo.saveFavorites(updated)
    val q = (_uiState.value.toolOverlay as? ToolOverlay.FavoritesList)?.query.orEmpty()
    _uiState.update { it.copy(toolOverlay = ToolOverlay.FavoritesList(updated, q)) }
}

fun ChatLocalViewModel.deleteFavorite(item: FavoriteItem) {
    val updated = repo.loadFavorites().filterNot { it.timestamp == item.timestamp && it.text == item.text }
    repo.saveFavorites(updated)
    val q = (_uiState.value.toolOverlay as? ToolOverlay.FavoritesList)?.query.orEmpty()
    _uiState.update {
        it.copy(
            toolOverlay = ToolOverlay.FavoritesList(updated, q),
            favoritesCount = updated.size,
        )
    }
}
