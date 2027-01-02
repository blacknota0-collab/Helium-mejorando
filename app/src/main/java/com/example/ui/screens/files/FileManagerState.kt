package com.example.ui.screens.files

import android.content.Context
import android.net.Uri
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.compose.material3.DrawerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.data.files.FileManagerEngine
import com.example.data.files.FileSection
import com.example.data.files.FmBookmark
import com.example.data.files.FmClipboard
import com.example.data.files.FmSafMount
import com.example.data.files.FmSortField
import com.example.data.files.FmStorageSummary
import com.example.data.files.ManagedEntry
import com.example.data.teledrive.TeleDriveDao
import com.example.data.teledrive.TeleDriveFolderEntity
import com.example.data.teledrive.db.DriveDao
import com.example.ui.screens.files.DriveQuickFilter
import kotlinx.coroutines.CoroutineScope

internal class FmState(context: Context) {
    var section by mutableStateOf<FileSection>(FileSection.APP_STORAGE)
    var currentDirPath by mutableStateOf<String>("")
    var activeSafMount by mutableStateOf<FmSafMount?>(null)
    var showHidden by mutableStateOf<Boolean>(FileManagerEngine.loadShowHidden(context))
    var bookmarks by mutableStateOf<List<FmBookmark>>(FileManagerEngine.loadBookmarks(context))
    var safMounts by mutableStateOf<List<FmSafMount>>(FileManagerEngine.loadSafMounts(context))
    var storageSummary by mutableStateOf<FmStorageSummary>(FileManagerEngine.getStorageSummary(context))
    var refreshTick by mutableIntStateOf(0)
    var searchOpen by mutableStateOf(false)
    var searchQuery by mutableStateOf("")
    var activeQuickFilter by mutableStateOf<DriveQuickFilter?>(null)
    var sortField by mutableStateOf<FmSortField>(FmSortField.NAME)
    var sortAsc by mutableStateOf(true)
    var isGrid by mutableStateOf(false)
    var selectedIds by mutableStateOf<Set<String>>(setOf<String>())
    var clipboard by mutableStateOf<FmClipboard?>(null)
    var topMenuOpen by mutableStateOf(false)
    var sortMenuOpen by mutableStateOf(false)
    var fabMenuOpen by mutableStateOf(false)
    var openItemMenuId by mutableStateOf<String?>(null)
    var showNewFolderDialog by mutableStateOf(false)
    var showGoToDialog by mutableStateOf(false)
    var renameTarget by mutableStateOf<ManagedEntry?>(null)
    var compressTargets by mutableStateOf<List<ManagedEntry>?>(null)
    var deleteTargets by mutableStateOf<List<ManagedEntry>?>(null)
    var propertiesTarget by mutableStateOf<ManagedEntry?>(null)
    var previewTarget by mutableStateOf<ManagedEntry?>(null)
    var actionSheetTarget by mutableStateOf<ManagedEntry?>(null)
    var rawLocalEntries by mutableStateOf<List<ManagedEntry>>(emptyList())
    var statusBanner by mutableStateOf<String?>(null)
    var isSyncingCloud by mutableStateOf(false)
    var showCloudSheet by mutableStateOf(false)
    var cloudSheetTab by mutableIntStateOf(0)
    val downloadProgress = mutableStateMapOf<Int, Int>()
}

// Se crea en cada recomposición para que las secciones no queden sin refrescar
internal class FmDeps(val fmState: FmState) {
    lateinit var context: Context
    lateinit var scope: CoroutineScope
    lateinit var drawerState: DrawerState
    lateinit var dao: TeleDriveDao
    var driveDao: DriveDao? = null
    lateinit var cloudFolders: List<TeleDriveFolderEntity>
    lateinit var toast: (String) -> Unit
    lateinit var safTreeLauncher: ManagedActivityResultLauncher<Uri?, Uri?>
    lateinit var importFileLauncher: ManagedActivityResultLauncher<Array<String>, Uri?>
    lateinit var cloudEntries: List<ManagedEntry>
    lateinit var trashEntries: List<ManagedEntry>
    lateinit var displayedEntries: List<ManagedEntry>
    var folderCount = 0
    var fileCount = 0
    var isVirtualRoot = false
    var canGoUp = false
    lateinit var currentBookmarkKey: String
    var isCurrentBookmarked = false
    lateinit var goUp: () -> Unit
    lateinit var openEntry: (ManagedEntry) -> Unit
    lateinit var uploadToTeleDrive: (ManagedEntry) -> Unit
    lateinit var uploadBatchToTeleDrive: (List<ManagedEntry>) -> Unit
    lateinit var onBack: () -> Unit
    var onOpenInNeriPlayer: (() -> Unit)? = null
    var onSendTextToLocalAi: ((fileName: String, content: String, sourcePath: String) -> Unit)? = null
}
