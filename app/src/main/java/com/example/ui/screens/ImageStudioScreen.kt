package com.example.ui.screens

import com.example.ui.viewmodel.*
import android.app.Activity
import android.app.KeyguardManager
import android.os.PowerManager
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.image.GeneratedImageRecord
import com.example.data.image.ImageStudioState
import com.example.data.image.LocalImageModel
import com.example.ui.screens.imagestudio.AlbumsDialog
import com.example.ui.screens.imagestudio.GalleryToolsDialog
import com.example.ui.screens.imagestudio.ImageStudioGalleryTab
import com.example.ui.screens.imagestudio.ImageStudioGenerateTab
import com.example.ui.screens.imagestudio.ModelProfileDialog
import com.example.ui.screens.imagestudio.PresetsDialog
import com.example.ui.screens.imagestudio.ProImageDetailDialog
import com.example.ui.screens.imagestudio.PromptBlenderDialog
import com.example.ui.screens.imagestudio.QuickImageEditorDialog
import com.example.ui.screens.imagestudio.SavedSeedsDialog
import com.example.ui.screens.imagestudio.StoryboardDialog
import com.example.ui.screens.imagestudio.StudyCardDialog
import com.example.ui.screens.imagestudio.TournamentDialog
import com.example.ui.screens.imagestudio.TrashDialog
import com.example.ui.screens.imagestudio.VaultPinDialog
import com.example.ui.screens.imagestudio.XYMatrixDialog
import com.example.ui.theme.LocalChatColors
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.applyBlendedPrompt
import com.example.ui.viewmodel.applyImagePreset
import com.example.ui.viewmodel.applyRandomStudioIdea
import com.example.ui.viewmodel.applyRecordAsWallpaper
import com.example.ui.viewmodel.applySavedSeed
import com.example.ui.viewmodel.applyStudyCardPrompt
import com.example.ui.viewmodel.assignImagesToAlbum
import com.example.ui.viewmodel.clearImageQueue
import com.example.ui.viewmodel.compressGalleryToWebP
import com.example.ui.viewmodel.createContactSheetFromRecords
import com.example.ui.viewmodel.createImageAlbum
import com.example.ui.viewmodel.deleteImageAlbum
import com.example.ui.viewmodel.deleteImagePreset
import com.example.ui.viewmodel.deleteSavedSeed
import com.example.ui.viewmodel.describeImageToStudioPrompt
import com.example.ui.viewmodel.emptyImageTrash
import com.example.ui.viewmodel.enqueueCurrentStudioBatch
import com.example.ui.viewmodel.exportBitmapToDeviceGallery
import com.example.ui.viewmodel.importPromptFromPngUri
import com.example.ui.viewmodel.launchStoryboard
import com.example.ui.viewmodel.launchXYMatrix
import com.example.ui.viewmodel.lockLatestStudioSeed
import com.example.ui.viewmodel.lockVault
import com.example.ui.viewmodel.markVaultUnlockedFromDevice
import com.example.ui.viewmodel.redoStudioPrompt
import com.example.ui.viewmodel.refreshThermalStatus
import com.example.ui.viewmodel.removeQueuedImageJob
import com.example.ui.viewmodel.restoreTrashedImages
import com.example.ui.viewmodel.resumeImageQueueIgnoringThermal
import com.example.ui.viewmodel.runHiresFix
import com.example.ui.viewmodel.saveCurrentAsPreset
import com.example.ui.viewmodel.saveModelProfileMeta
import com.example.ui.viewmodel.saveStudioSeed
import com.example.ui.viewmodel.setImagesInVault
import com.example.ui.viewmodel.setRandomStudioSeed
import com.example.ui.viewmodel.setupVaultPin
import com.example.ui.viewmodel.stepStudioSeed
import com.example.ui.viewmodel.undoLastTrash
import com.example.ui.viewmodel.undoStudioPrompt
import com.example.ui.viewmodel.unlockVaultWithPin
import com.example.ui.viewmodel.upscaleRecord2xAndSave
import kotlinx.coroutines.flow.distinctUntilChangedBy

/**
 * Orchestrator for the local Image Studio screen (Generar · Galería).
 */
@Composable
fun ImageStudioView(
    studio: ImageStudioState,
    hasLlmModel: Boolean,
    viewModel: ChatLocalViewModel,
    onPickModelZip: () -> Unit,
    onShareImage: (GeneratedImageRecord) -> Unit,
    onSaveToGallery: (GeneratedImageRecord) -> Unit,
    onSendToChat: (GeneratedImageRecord) -> Unit,
) {
    val context = LocalContext.current
    val extra = LocalChatColors.current
    var activeTab by remember { mutableIntStateOf(0) }
    var showNegative by remember { mutableStateOf(false) }
    var modelToDelete by remember { mutableStateOf<LocalImageModel?>(null) }
    var modelToInspect by remember { mutableStateOf<LocalImageModel?>(null) }
    var viewingRecord by remember { mutableStateOf<GeneratedImageRecord?>(null) }
    var quickEditRecord by remember { mutableStateOf<GeneratedImageRecord?>(null) }
    var showPresetsDialog by remember { mutableStateOf(false) }
    var showSavedSeedsDialog by remember { mutableStateOf(false) }
    var showBlenderDialog by remember { mutableStateOf(false) }
    var showXYMatrixDialog by remember { mutableStateOf(false) }
    var showStoryboardDialog by remember { mutableStateOf(false) }
    var showStudyCardDialog by remember { mutableStateOf(false) }
    var showAlbumsDialog by remember { mutableStateOf(false) }
    var albumAssignIds by remember { mutableStateOf<Set<String>?>(null) }
    var showTrashDialog by remember { mutableStateOf(false) }
    var showVaultDialog by remember { mutableStateOf(false) }
    var showGalleryToolsDialog by remember { mutableStateOf(false) }
    var tournamentCandidates by remember { mutableStateOf<List<GeneratedImageRecord>?>(null) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var confirmBatchDelete by remember { mutableStateOf(false) }

    val selectedModel = remember(studio.models, studio.selectedModelId) {
        studio.models.firstOrNull { it.id == studio.selectedModelId }
    }
    val hasVaeEncoderModel = remember(selectedModel) {
        selectedModel?.hasImg2Img == true
    }
    val keyguard = remember(context) { context.getSystemService(KeyguardManager::class.java) }
    val canUseDeviceLock = remember(keyguard) { keyguard?.isDeviceSecure == true }

    // Zero-permission Photo Pickers for PNG metadata import & Vision Image -> Prompt
    val pngMetaPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.importPromptFromPngUri(uri)
    }
    val visionPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.describeImageToStudioPrompt(uri)
    }
    val deviceUnlockLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            viewModel.markVaultUnlockedFromDevice()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshImageStudio()
        viewModel.refreshThermalStatus()
    }

    // Keep screen awake cleanly via window flag + sustained performance mode during active generation.
    DisposableEffect(studio.isGenerating, context) {
        val activity = context as? Activity
        val window = activity?.window
        val pm = context.getSystemService(PowerManager::class.java)
        val supportsSustained = pm?.isSustainedPerformanceModeSupported == true
        if (studio.isGenerating) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (supportsSustained) runCatching { window?.setSustainedPerformanceMode(true) }
        }
        onDispose {
            if (studio.isGenerating) {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                if (supportsSustained) runCatching { window?.setSustainedPerformanceMode(false) }
            }
        }
    }

    // Podamos selectedIds solo cuando el conjunto de IDs de la galería cambia realmente
    // (no en cada actualización interna de records).
    LaunchedEffect(Unit) {
        snapshotFlow { studio.gallery.map { it.id }.toSet() }
            .distinctUntilChangedBy { it }
            .collect { validIds ->
                val pruned = selectedIds.intersect(validIds)
                if (pruned.size != selectedIds.size) selectedIds = pruned
                if (pruned.isEmpty() && studio.gallery.isEmpty()) selectionMode = false
            }
    }

    val visibleGalleryIds = remember(studio.gallery, studio.showVaultOnly) {
        studio.gallery.filter { it.isInVault == studio.showVaultOnly }.map { it.id }.toSet()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { viewModel.closeImageStudio() },
                        modifier = Modifier.testTag("image_studio_back_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back_content_desc))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.image_studio_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(
                                if (studio.runtime.isBinaryPresent) R.string.image_studio_subtitle_ready
                                else R.string.image_studio_subtitle_pending,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (studio.runtime.isBinaryPresent) StatusSuccess else extra.mutedText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (studio.runtime.isServerRunning) {
                        IconButton(
                            onClick = { viewModel.unloadImageServer() },
                            modifier = Modifier.testTag("image_studio_unload_button"),
                        ) {
                            Icon(
                                Icons.Outlined.Memory,
                                contentDescription = stringResource(R.string.image_studio_unload_desc),
                                tint = extra.accent,
                            )
                        }
                    }
                }
                PrimaryTabRow(selectedTabIndex = activeTab) {
                    Tab(
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                        text = { Text(stringResource(R.string.image_studio_tab_generate)) },
                        modifier = Modifier.testTag("image_studio_tab_generate"),
                    )
                    Tab(
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                        text = {
                            Text(
                                stringResource(
                                    R.string.image_studio_tab_gallery,
                                    studio.gallery.count { !it.isInVault },
                                ),
                            )
                        },
                        modifier = Modifier.testTag("image_studio_tab_gallery"),
                    )
                }
            }
        }

        if (activeTab == 0) {
            ImageStudioGenerateTab(
                studio = studio,
                hasLlmModel = hasLlmModel,
                showNegative = showNegative,
                onToggleNegative = { showNegative = !showNegative },
                onUpdateState = { viewModel.updateImageStudioState(it) },
                onOpenLocalDream = { viewModel.launchLocalDream() },
                onSelectModel = { viewModel.selectImageModel(it.id) },
                onInspectModel = { modelToInspect = it },
                onImportZip = onPickModelZip,
                onRequestDeleteModel = { modelToDelete = it },
                onEnhancePrompt = { viewModel.enhanceStudioPromptWithLlm(it) },
                onEnhanceNegativePrompt = { viewModel.enhanceStudioNegativePromptWithLlm(it) },
                onUndoPrompt = { viewModel.undoStudioPrompt() },
                onRedoPrompt = { viewModel.redoStudioPrompt() },
                onRandomIdea = { viewModel.applyRandomStudioIdea() },
                onOpenPresets = { showPresetsDialog = true },
                onOpenSavedSeeds = { showSavedSeedsDialog = true },
                onOpenBlender = { showBlenderDialog = true },
                onOpenXYMatrix = { showXYMatrixDialog = true },
                onImportPngMeta = {
                    pngMetaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onDescribePhotoToPrompt = {
                    visionPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onOpenStoryboard = { showStoryboardDialog = true },
                onOpenStudyCard = { showStudyCardDialog = true },
                onLockSeed = { viewModel.lockLatestStudioSeed() },
                onRandomSeed = { viewModel.setRandomStudioSeed() },
                onStepSeed = { viewModel.stepStudioSeed(it) },
                onGenerate = { viewModel.enqueueCurrentStudioBatch(startImmediately = true) },
                onEnqueueOnly = { viewModel.enqueueCurrentStudioBatch(startImmediately = false) },
                onRemoveQueuedJob = { viewModel.removeQueuedImageJob(it) },
                onClearQueue = { viewModel.clearImageQueue() },
                onResumeThermal = { viewModel.resumeImageQueueIgnoringThermal() },
                onCancel = { viewModel.cancelImageGeneration() },
                onOpenResult = { viewingRecord = it },
                onSaveToGallery = onSaveToGallery,
                onShareImage = onShareImage,
                onSendToChat = onSendToChat,
                modifier = Modifier.weight(1f),
            )
        } else {
            ImageStudioGalleryTab(
                studio = studio,
                selectionMode = selectionMode,
                selectedIds = selectedIds,
                onEnterSelectionMode = { selectionMode = true },
                onExitSelectionMode = {
                    selectionMode = false
                    selectedIds = emptySet()
                },
                onToggleSelect = { id ->
                    selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
                },
                onSelectLongClick = { id ->
                    selectionMode = true
                    if (id !in selectedIds) selectedIds = selectedIds + id
                },
                onToggleSelectAll = {
                    val allSelected = selectedIds.size == visibleGalleryIds.size && visibleGalleryIds.isNotEmpty()
                    selectedIds = if (allSelected) emptySet() else visibleGalleryIds
                },
                onBatchSave = { records ->
                    viewModel.saveGeneratedImagesToGallery(records)
                    selectionMode = false
                    selectedIds = emptySet()
                },
                onCreateContactSheet = { records ->
                    viewModel.createContactSheetFromRecords(records)
                    selectionMode = false
                    selectedIds = emptySet()
                },
                onStartTournament = { records -> tournamentCandidates = records },
                onRequestBatchDelete = { confirmBatchDelete = true },
                onAssignSelectedToAlbum = {
                    albumAssignIds = selectedIds
                    showAlbumsDialog = true
                },
                onToggleSelectedVault = { moveToVault ->
                    viewModel.setImagesInVault(selectedIds, moveToVault)
                    selectionMode = false
                    selectedIds = emptySet()
                },
                onSearchQueryChange = { q ->
                    viewModel.updateImageStudioState { it.copy(gallerySearchQuery = q) }
                },
                onSelectTagFilter = { tag ->
                    viewModel.updateImageStudioState { it.copy(galleryTagFilter = tag) }
                },
                onOpenAlbums = {
                    albumAssignIds = null
                    showAlbumsDialog = true
                },
                onOpenTrash = { showTrashDialog = true },
                onOpenVault = {
                    if (studio.vaultUnlocked) {
                        viewModel.updateImageStudioState { it.copy(showVaultOnly = true) }
                    } else {
                        showVaultDialog = true
                    }
                },
                onLockVault = { viewModel.lockVault() },
                onOpenGalleryTools = { showGalleryToolsDialog = true },
                onUndoTrash = { viewModel.undoLastTrash() },
                onOpenRecord = { viewingRecord = it },
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (showPresetsDialog) {
        PresetsDialog(
            studio = studio,
            onDismiss = { showPresetsDialog = false },
            onSavePreset = { name, includeSeed -> viewModel.saveCurrentAsPreset(name, includeSeed) },
            onApplyPreset = { viewModel.applyImagePreset(it) },
            onDeletePreset = { viewModel.deleteImagePreset(it) },
        )
    }

    if (showSavedSeedsDialog) {
        SavedSeedsDialog(
            studio = studio,
            onDismiss = { showSavedSeedsDialog = false },
            onSaveSeed = { name, seed, modelName, snippet, previewPath ->
                viewModel.saveStudioSeed(name, seed, modelName, snippet, previewPath)
            },
            onApplySeed = { viewModel.applySavedSeed(it) },
            onDeleteSeed = { viewModel.deleteSavedSeed(it) },
        )
    }

    if (showBlenderDialog) {
        PromptBlenderDialog(
            currentPrompt = studio.prompt,
            presets = studio.presets,
            onDismiss = { showBlenderDialog = false },
            onApplyBlend = { a, b, w -> viewModel.applyBlendedPrompt(a, b, w) },
        )
    }

    if (showXYMatrixDialog) {
        XYMatrixDialog(
            studio = studio,
            onDismiss = { showXYMatrixDialog = false },
            onLaunch = { xAxis, yAxis, cfgs, steps, modelIds ->
                viewModel.launchXYMatrix(xAxis, yAxis, cfgs, steps, modelIds)
            },
        )
    }

    if (showStoryboardDialog) {
        StoryboardDialog(
            onDismiss = { showStoryboardDialog = false },
            onLaunch = { story, style, keepSeed -> viewModel.launchStoryboard(story, style, keepSeed) },
        )
    }

    if (showStudyCardDialog) {
        StudyCardDialog(
            onDismiss = { showStudyCardDialog = false },
            onApply = { topic, detail -> viewModel.applyStudyCardPrompt(topic, detail) },
        )
    }

    if (showAlbumsDialog) {
        val assignTarget = albumAssignIds
        AlbumsDialog(
            albums = studio.albums,
            activeAlbumId = if (assignTarget != null) null else studio.activeAlbumFilter,
            assignMode = assignTarget != null,
            onDismiss = {
                showAlbumsDialog = false
                albumAssignIds = null
            },
            onCreateAlbum = { viewModel.createImageAlbum(it) },
            onDeleteAlbum = { viewModel.deleteImageAlbum(it) },
            onSelectAlbum = { albumId ->
                if (assignTarget != null) {
                    viewModel.assignImagesToAlbum(assignTarget, albumId)
                    selectionMode = false
                    selectedIds = emptySet()
                } else {
                    viewModel.updateImageStudioState { it.copy(activeAlbumFilter = albumId, showVaultOnly = false) }
                }
            },
        )
    }

    if (showTrashDialog) {
        TrashDialog(
            trash = studio.trash,
            onDismiss = { showTrashDialog = false },
            onRestore = { viewModel.restoreTrashedImages(it) },
            onEmptyTrash = { viewModel.emptyImageTrash() },
        )
    }

    if (showVaultDialog) {
        VaultPinDialog(
            isSetup = !studio.vaultConfig.isConfigured,
            canUseDeviceLock = canUseDeviceLock && studio.vaultConfig.useDeviceLock,
            onDismiss = { showVaultDialog = false },
            onConfirmPin = { pin, useDevLock ->
                if (!studio.vaultConfig.isConfigured) {
                    viewModel.setupVaultPin(pin, useDevLock)
                    viewModel.updateImageStudioState { it.copy(showVaultOnly = true) }
                } else {
                    viewModel.unlockVaultWithPin(pin)
                }
            },
            onRequestDeviceUnlock = {
                val activity = context as? Activity
                val prompted = activity != null && com.example.data.util.BiometricAuthHelper.promptUnlock(
                    activity = activity,
                    title = "Bóveda privada",
                    subtitle = "Usa tu huella o bloqueo para abrir las imágenes ocultas",
                    onSuccess = { viewModel.markVaultUnlockedFromDevice() },
                    onError = { msg ->
                        if (msg.isNotBlank()) viewModel.emitToast(msg)
                    },
                )
                if (!prompted) {
                    @Suppress("DEPRECATION")
                    val intent = keyguard?.createConfirmDeviceCredentialIntent(
                        "Bóveda privada",
                        "Confirma tu identidad para abrir las imágenes ocultas",
                    )
                    if (intent != null) deviceUnlockLauncher.launch(intent)
                }
            },
        )
    }

    if (showGalleryToolsDialog) {
        GalleryToolsDialog(
            studio = studio,
            onDismiss = { showGalleryToolsDialog = false },
            onToggleStripMetadata = { strip ->
                viewModel.updateImageStudioState { it.copy(stripMetadataOnShare = strip) }
            },
            onCompressToWebP = { viewModel.compressGalleryToWebP() },
        )
    }

    tournamentCandidates?.let { candidates ->
        TournamentDialog(
            candidates = candidates,
            onDismiss = { tournamentCandidates = null },
            onKeepWinnerAndDeleteRest = { _, eliminated ->
                if (eliminated.isNotEmpty()) viewModel.deleteGeneratedImages(eliminated)
                selectionMode = false
                selectedIds = emptySet()
            },
            onUseWinnerSeed = { winner ->
                viewModel.updateImageStudioState {
                    it.copy(
                        seedText = winner.seed.takeIf { s -> s >= 0 }?.toString().orEmpty(),
                        seedLocked = winner.seed >= 0,
                        steps = winner.steps,
                        cfg = winner.cfg,
                        pendingParentRecordId = winner.id,
                    )
                }
                activeTab = 0
            },
        )
    }

    modelToInspect?.let { model ->
        ModelProfileDialog(
            model = model,
            profile = studio.modelProfiles[model.id],
            onDismiss = { modelToInspect = null },
            onSave = { notes, recSteps, recCfg, applyNow ->
                viewModel.saveModelProfileMeta(model.id, notes, recSteps, recCfg, applyNow)
            },
        )
    }

    if (confirmBatchDelete) {
        // Memoizamos la lista de elementos a borrar para no re-filtrar en cada recomposición.
        val toDelete = remember(studio.gallery, selectedIds) {
            studio.gallery.filter { it.id in selectedIds }
        }
        AlertDialog(
            onDismissRequest = { confirmBatchDelete = false },
            title = { Text("Mover a Papelera") },
            text = {
                Text(
                    if (toDelete.size == 1) "¿Mover la imagen seleccionada a la Papelera (30 días)?"
                    else "¿Mover las ${toDelete.size} imágenes seleccionadas a la Papelera (30 días)?",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteGeneratedImages(toDelete)
                    confirmBatchDelete = false
                    selectionMode = false
                    selectedIds = emptySet()
                }) { Text("Mover (${toDelete.size})", color = StatusError) }
            },
            dismissButton = {
                TextButton(onClick = { confirmBatchDelete = false }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }

    modelToDelete?.let { model ->
        AlertDialog(
            onDismissRequest = { modelToDelete = null },
            title = { Text("Eliminar modelo") },
            text = { Text("¿Borrar «${model.name}» (${model.sizeBytes / 1_048_576} MB) del almacenamiento de la app?") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteImageModel(model)
                    modelToDelete = null
                }) { Text(stringResource(R.string.common_delete), color = StatusError) }
            },
            dismissButton = {
                TextButton(onClick = { modelToDelete = null }) { Text(stringResource(R.string.common_cancel)) }
            },
        )
    }

    viewingRecord?.let { record ->
        ProImageDetailDialog(
            record = record,
            gallery = studio.gallery,
            hasVaeEncoderModel = hasVaeEncoderModel,
            onSelectRecord = { viewingRecord = it },
            onDismiss = { viewingRecord = null },
            onSave = { onSaveToGallery(record) },
            onShare = { onShareImage(record) },
            onReusePrompt = {
                viewModel.updateImageStudioState {
                    it.copy(
                        prompt = record.prompt,
                        negativePrompt = record.negativePrompt.ifBlank { it.negativePrompt },
                        seedText = record.seed.takeIf { s -> s >= 0 }?.toString().orEmpty(),
                        seedLocked = record.seed >= 0,
                        steps = record.steps,
                        cfg = record.cfg,
                        pendingParentRecordId = record.id,
                    )
                }
                viewingRecord = null
                activeTab = 0
            },
            onUpscale2x = {
                viewingRecord = null
                viewModel.upscaleRecord2xAndSave(record)
            },
            onHiresFix = {
                viewingRecord = null
                activeTab = 0
                viewModel.runHiresFix(record)
            },
            onApplyWallpaper = { viewModel.applyRecordAsWallpaper(record) },
            onOpenQuickEditor = {
                quickEditRecord = record
                viewingRecord = null
            },
            onMoveToAlbum = {
                albumAssignIds = setOf(record.id)
                showAlbumsDialog = true
            },
            onToggleVault = {
                viewModel.setImagesInVault(setOf(record.id), !record.isInVault)
                viewingRecord = null
            },
            onSendToChat = {
                viewingRecord = null
                onSendToChat(record)
            },
            onDelete = {
                viewModel.deleteGeneratedImage(record)
                viewingRecord = null
            },
        )
    }

    quickEditRecord?.let { record ->
        QuickImageEditorDialog(
            record = record,
            onDismiss = { quickEditRecord = null },
            onExport = { bmp, fmt, quality -> viewModel.exportBitmapToDeviceGallery(bmp, fmt, quality) },
        )
    }
}