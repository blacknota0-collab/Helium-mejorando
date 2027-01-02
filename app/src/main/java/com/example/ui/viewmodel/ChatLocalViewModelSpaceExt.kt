package com.example.ui.viewmodel

import com.example.data.model.SpaceItemType
import com.example.data.model.SpaceSource

/**
 * Extensiones de «Espacio» unificado: abre el overlay con origen y filtro
 * concretos y atajos usados por Hub / Library / Home.
 *
 * Compatibilidad: [openUnifiedSpace] sin args se mantiene en CloudAiChatExt
 * y delega aquí con valores por defecto.
 */

/** Abre Espacio con origen y filtro opcionales. */
fun ChatLocalViewModel.openUnifiedSpace(
    source: SpaceSource = SpaceSource.LOCAL,
    filter: SpaceItemType = SpaceItemType.TODO,
) {
    returnToSpace = false
    _uiState.update {
        it.copy(
            toolOverlay = ToolOverlay.UnifiedSpace(
                source = source,
                filter = filter,
            ),
        )
    }
}

fun ChatLocalViewModel.openSpacePhotos() =
    openUnifiedSpace(source = SpaceSource.LOCAL, filter = SpaceItemType.FOTOS)

fun ChatLocalViewModel.openSpaceMusic() =
    openUnifiedSpace(source = SpaceSource.LOCAL, filter = SpaceItemType.MUSICA)

fun ChatLocalViewModel.openSpaceVideo() =
    openUnifiedSpace(source = SpaceSource.LOCAL, filter = SpaceItemType.VIDEO)

fun ChatLocalViewModel.openSpaceTeleDrive() =
    openUnifiedSpace(source = SpaceSource.TELEDRIVE, filter = SpaceItemType.TODO)

fun ChatLocalViewModel.openSpaceFiles() =
    openUnifiedSpace(source = SpaceSource.LOCAL, filter = SpaceItemType.CARPETAS)

fun ChatLocalViewModel.openSpaceDocs() =
    openUnifiedSpace(source = SpaceSource.LOCAL, filter = SpaceItemType.DOCS)
