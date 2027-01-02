package com.example.ui.viewmodel

import com.example.data.model.SpaceItemType
import com.example.data.model.SpaceSource
import kotlinx.coroutines.flow.update

/**
 * Extensiones de «Espacio» unificado: abre el overlay con origen y filtro
 * concretos y atajos usados por Hub / Library / Home.
 */

fun ChatLocalViewModel.openUnifiedSpace(
    source: SpaceSource = SpaceSource.LOCAL,
    filter: SpaceItemType = SpaceItemType.TODO,
) {
    when {
        filter == SpaceItemType.FOTOS -> openMediaCenter(MediaCenterTab.IMAGES)
        filter == SpaceItemType.MUSICA -> openMediaCenter(MediaCenterTab.MUSIC)
        filter == SpaceItemType.VIDEO -> openMediaCenter(MediaCenterTab.VIDEOS)
        filter == SpaceItemType.DOCS -> openLibrary()
        else -> openFileManager()
    }
}

fun ChatLocalViewModel.openSpacePhotos() = openMediaCenter(MediaCenterTab.IMAGES)

fun ChatLocalViewModel.openSpaceMusic() = openMediaCenter(MediaCenterTab.MUSIC)

fun ChatLocalViewModel.openSpaceVideo() = openMediaCenter(MediaCenterTab.VIDEOS)

fun ChatLocalViewModel.openSpaceTeleDrive() = openFileManager()

fun ChatLocalViewModel.openSpaceFiles() = openFileManager()

fun ChatLocalViewModel.openSpaceDocs() = openLibrary()
