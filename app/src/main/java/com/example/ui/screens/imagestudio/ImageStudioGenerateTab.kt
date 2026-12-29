package com.example.ui.screens.imagestudio

import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.outlined.AddToQueue
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.MovieCreation
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.image.GeneratedImageRecord
import com.example.data.image.ImageBatchTools
import com.example.data.image.ImagePromptTools
import com.example.data.image.ImageStudioState
import com.example.data.image.LocalImageModel
import com.example.data.model.TextProcessing
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.LocalChatColors
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess

val STUDIO_STYLES = linkedMapOf(
    "Realismo" to "photorealistic, natural skin texture, raw photo",
    "Anime" to "anime style, masterpiece, best quality",
    "Retrato" to "portrait, upper body, detailed face, soft light",
    "Cyberpunk" to "cyberpunk, neon lights, futuristic city",
    "Fantasía" to "fantasy art, magical atmosphere",
    "Cinematográfico" to "cinematic lighting, film still, depth of field",
    "Acuarela" to "watercolor painting, soft colors",
)

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ImageStudioGenerateTab(
    studio: ImageStudioState,
    hasLlmModel: Boolean,
    showNegative: Boolean,
    onToggleNegative: () -> Unit,
    onUpdateState: ((ImageStudioState) -> ImageStudioState) -> Unit,
    onOpenLocalDream: () -> Unit,
    onSelectModel: (LocalImageModel) -> Unit,
    onInspectModel: (LocalImageModel) -> Unit,
    onImportZip: () -> Unit,
    onRequestDeleteModel: (LocalImageModel) -> Unit,
    onEnhancePrompt: (String) -> Unit,
    onEnhanceNegativePrompt: (String) -> Unit,
    onUndoPrompt: () -> Unit,
    onRedoPrompt: () -> Unit,
    onRandomIdea: () -> Unit,
    onOpenPresets: () -> Unit,
    onOpenSavedSeeds: () -> Unit,
    onOpenBlender: () -> Unit,
    onOpenXYMatrix: () -> Unit,
    onImportPngMeta: () -> Unit,
    onDescribePhotoToPrompt: () -> Unit,
    onOpenStoryboard: () -> Unit,
    onOpenStudyCard: () -> Unit,
    onLockSeed: () -> Unit,
    onRandomSeed: () -> Unit,
    onStepSeed: (Long) -> Unit,
    onGenerate: () -> Unit,
    onEnqueueOnly: () -> Unit,
    onRemoveQueuedJob: (String) -> Unit,
    onClearQueue: () -> Unit,
    onResumeThermal: () -> Unit,
    onCancel: () -> Unit,
    onOpenResult: (GeneratedImageRecord) -> Unit,
    onSaveToGallery: (GeneratedImageRecord) -> Unit,
    onShareImage: (GeneratedImageRecord) -> Unit,
    onSendToChat: (GeneratedImageRecord) -> Unit,
    modifier: Modifier = Modifier,
) {
    val extra = LocalChatColors.current
    val context = LocalContext.current
    var showBuilder by remember { mutableStateOf(false) }
    var showMoreTools by remember { mutableStateOf(false) }
    var showWildcards by remember { mutableStateOf(false) }

    val selectedModel = remember(studio.models, studio.selectedModelId) {
        studio.models.firstOrNull { it.id == studio.selectedModelId }
    }
    val clipSplit = remember(studio.prompt) { ImagePromptTools.splitClipOverflow(studio.prompt) }
    val promptIssues = remember(studio.prompt, studio.negativePrompt) {
        ImagePromptTools.analyzePrompt(studio.prompt, studio.negativePrompt)
    }
    val tagSuggestions = remember(studio.prompt) { ImagePromptTools.suggestTags(studio.prompt) }
    val wildcardCount = remember(studio.prompt) { ImageBatchTools.countCombinations(studio.prompt) }
    val hasWildcards = remember(studio.prompt) { ImageBatchTools.hasWildcards(studio.prompt) }
    val visibleIssues = remember(promptIssues) { promptIssues.filterNot { it.message.startsWith("Supera ") } }

    Column(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RuntimeStatusCard(
                studio = studio,
                onOpenLocalDream = onOpenLocalDream,
            )

            ModelPickerCard(
                studio = studio,
                onSelectModel = onSelectModel,
                onInspectModel = onInspectModel,
                onImportZip = onImportZip,
                onRequestDelete = onRequestDeleteModel,
            )

            // Compact studio toolbar with grouped "Más herramientas" sheet
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AssistChip(
                    onClick = onOpenPresets,
                    label = { Text("Recetas (${studio.presets.size})") },
                    leadingIcon = { Icon(Icons.Outlined.Bookmark, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("image_open_presets_button"),
                )
                AssistChip(
                    onClick = onOpenSavedSeeds,
                    label = { Text("Semillas (${studio.savedSeeds.size})") },
                    leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("image_open_seeds_button"),
                )
                AssistChip(
                    onClick = { showMoreTools = true },
                    label = { Text("Más") },
                    leadingIcon = { Icon(Icons.Outlined.MoreHoriz, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("image_more_tools_button"),
                )
                IconButton(
                    enabled = studio.promptUndoStack.isNotEmpty(),
                    onClick = onUndoPrompt,
                    modifier = Modifier.testTag("image_undo_prompt_button"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Deshacer prompt")
                }
                IconButton(
                    enabled = studio.promptRedoStack.isNotEmpty(),
                    onClick = onRedoPrompt,
                    modifier = Modifier.testTag("image_redo_prompt_button"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Rehacer prompt")
                }
            }

            // Prompt editor with live CLIP 77-token budget bar (green -> amber -> red)
            val limit = ImagePromptTools.CLIP_TOKEN_LIMIT
            val isOverLimit = clipSplit.totalTokens > limit
            val clipRatio = (clipSplit.totalTokens.toFloat() / limit).coerceIn(0f, 1f)
            val clipColor = when {
                isOverLimit -> StatusError
                clipSplit.totalTokens >= (limit * 0.8f).toInt() -> AccentAmber
                else -> StatusSuccess
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    value = studio.prompt,
                    onValueChange = { onUpdateState { s -> s.copy(prompt = it) } },
                    label = {
                        Text(
                            "Prompt (ES/EN · ~${clipSplit.totalTokens}/$limit tokens)",
                            color = if (isOverLimit) StatusError else Color.Unspecified,
                        )
                    },
                    placeholder = { Text("Ej: retrato cinematográfico bajo lluvia con luces neón") },
                    minLines = 3,
                    maxLines = 6,
                    isError = isOverLimit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("image_prompt_input"),
                )
                LinearProgressIndicator(
                    progress = { clipRatio },
                    color = clipColor,
                    trackColor = clipColor.copy(alpha = 0.16f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                )
            }

            // Tag weight quick adjuster + original ES idea reference
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (studio.originalIdeaEs.isNotBlank() && studio.originalIdeaEs != studio.prompt) {
                    Text(
                        "Idea ES: ${studio.originalIdeaEs}",
                        style = MaterialTheme.typography.labelSmall,
                        color = extra.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Text(
                        "Peso último tag:",
                        style = MaterialTheme.typography.labelSmall,
                        color = extra.mutedText,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    AssistChip(
                        onClick = { showWildcards = !showWildcards },
                        label = { Text(if (hasWildcards) "{a|b} · $wildcardCount" else "{a|b}") },
                        modifier = Modifier.testTag("image_toggle_wildcards_button"),
                    )
                    AssistChip(
                        enabled = studio.prompt.isNotBlank(),
                        onClick = {
                            onUpdateState { s -> s.copy(prompt = ImagePromptTools.bumpLastTagWeight(s.prompt, -0.1f)) }
                        },
                        label = { Text("− peso") },
                    )
                    AssistChip(
                        enabled = studio.prompt.isNotBlank(),
                        onClick = {
                            onUpdateState { s -> s.copy(prompt = ImagePromptTools.bumpLastTagWeight(s.prompt, 0.1f)) }
                        },
                        label = { Text("+ peso") },
                    )
                }
            }

            if (showWildcards) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ImageBatchTools.WILDCARD_TEMPLATES.forEach { (label, token) ->
                        key(label) {
                            AssistChip(
                                onClick = {
                                    onUpdateState { s ->
                                        val next = if (s.prompt.isBlank()) token else "${s.prompt.trimEnd(',', ' ')}, $token"
                                        s.copy(prompt = next)
                                    }
                                },
                                label = { Text("+ $label", style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }
            }

            if (tagSuggestions.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    tagSuggestions.forEach { tag ->
                        key(tag) {
                            AssistChip(
                                onClick = {
                                    onUpdateState { s ->
                                        val prefix = s.prompt.substringBeforeLast(',', "").trimEnd()
                                        val next = if (prefix.isEmpty()) tag else "$prefix, $tag"
                                        s.copy(prompt = next)
                                    }
                                },
                                label = { Text(tag, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }
            }

            if (clipSplit.overflowText.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StatusError.copy(alpha = 0.10f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "Fuera del límite (SD ignorará): ${clipSplit.overflowText}",
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusError,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
            visibleIssues.forEach { issue ->
                key(issue.message) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = (if (issue.isError) StatusError else extra.accent).copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = if (issue.isError) StatusError else extra.accent,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                issue.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (issue.isError) StatusError else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            // Style chips
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                STUDIO_STYLES.keys.forEach { label ->
                    key(label) {
                        val active = label in studio.selectedStyles
                        FilterChip(
                            selected = active,
                            onClick = {
                                onUpdateState { s ->
                                    val next = if (active) s.selectedStyles - label else s.selectedStyles + label
                                    s.copy(selectedStyles = next)
                                }
                            },
                            label = { Text(label) },
                        )
                    }
                }
            }

            // Collapsible Prompt Builder
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, extra.border.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { showBuilder = !showBuilder },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "Constructor rápido de prompt",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Icon(
                        if (showBuilder) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (showBuilder) "Ocultar constructor" else "Mostrar constructor",
                        tint = extra.mutedText,
                    )
                }
            }
            if (showBuilder) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ImagePromptTools.BUILDER_CATEGORIES.forEach { category ->
                        key(category.title) {
                            Text(
                                category.title,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = extra.accent,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                category.chips.forEach { (label, tag) ->
                                    key(label) {
                                        val present = tag.lowercase() in studio.prompt.lowercase()
                                        FilterChip(
                                            selected = present,
                                            onClick = {
                                                onUpdateState { s ->
                                                    s.copy(prompt = ImagePromptTools.appendTag(s.prompt, tag))
                                                }
                                            },
                                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (hasLlmModel) {
                OutlinedButton(
                    onClick = {
                        val stylesCsv = studio.selectedStyles.joinToString(", ") { STUDIO_STYLES.getValue(it) }
                        onEnhancePrompt(stylesCsv)
                    },
                    enabled = studio.prompt.isNotBlank() && !studio.isGenerating,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("image_enhance_prompt_button"),
                ) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.image_studio_enhance_prompt))
                }
            }

            // Negative prompt panel
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, extra.border.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onToggleNegative),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        stringResource(R.string.image_studio_negative_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Icon(
                        if (showNegative) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        contentDescription = if (showNegative) "Ocultar prompt negativo" else "Mostrar prompt negativo",
                        tint = extra.mutedText,
                    )
                }
            }

            if (showNegative) {
                val negTokens = remember(studio.negativePrompt) { TextProcessing.estimateTokens(studio.negativePrompt) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ImagePromptTools.NEGATIVE_PRESETS.forEach { (label, negValue) ->
                        key(label) {
                            AssistChip(
                                onClick = { onUpdateState { s -> s.copy(negativePrompt = negValue) } },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = studio.negativePrompt,
                    onValueChange = { onUpdateState { s -> s.copy(negativePrompt = it) } },
                    label = {
                        Text(
                            "Evitar en la imagen · ~$negTokens/${ImagePromptTools.CLIP_TOKEN_LIMIT} tokens",
                            color = if (negTokens > ImagePromptTools.CLIP_TOKEN_LIMIT) StatusError else Color.Unspecified,
                        )
                    },
                    minLines = 2,
                    maxLines = 5,
                    isError = negTokens > ImagePromptTools.CLIP_TOKEN_LIMIT,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("image_negative_prompt_input"),
                )
                if (hasLlmModel) {
                    OutlinedButton(
                        onClick = {
                            val stylesCsv = studio.selectedStyles.joinToString(", ") { STUDIO_STYLES.getValue(it) }
                            onEnhanceNegativePrompt(stylesCsv)
                        },
                        enabled = !studio.isGenerating && (
                            studio.negativePrompt.isNotBlank() ||
                                studio.prompt.isNotBlank() ||
                                studio.selectedStyles.isNotEmpty()
                            ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("image_enhance_negative_button"),
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.image_studio_enhance_negative))
                    }
                }
            }

            GenerationParametersCard(
                studio = studio,
                selectedModel = selectedModel,
                onUpdateState = onUpdateState,
                onLockSeed = onLockSeed,
                onRandomSeed = onRandomSeed,
                onStepSeed = onStepSeed,
                onOpenSavedSeeds = onOpenSavedSeeds,
            )

            if (studio.isThermalPaused) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = StatusError.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Outlined.Thermostat, contentDescription = null, tint = StatusError)
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Pausa térmica (${studio.thermalSnapshot.label})",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = StatusError,
                            )
                            Text(
                                "La cola se detuvo para enfriar el equipo. Quedan ${studio.pendingQueue.size} pendientes.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        OutlinedButton(onClick = onResumeThermal) { Text("Reanudar") }
                    }
                }
            }

            if (studio.pendingQueue.isNotEmpty()) {
                PendingQueueCard(
                    queue = studio.pendingQueue,
                    onRemove = onRemoveQueuedJob,
                    onClear = onClearQueue,
                )
            }

            if (studio.isGenerating || studio.livePreviewBytes != null) {
                LiveProgressCard(studio)
            }
            studio.errorText?.let { err ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = StatusError.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        err,
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusError,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            if (studio.isImportingModel) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = extra.accentSoft,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(
                            color = extra.accent,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            studio.importStatusText.ifBlank { "Importando modelo .zip…" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = extra.accent,
                        )
                    }
                }
            }

            studio.latestResult?.let { record ->
                LatestResultCard(
                    record = record,
                    onOpenFull = { onOpenResult(record) },
                    onSave = { onSaveToGallery(record) },
                    onShare = { onShareImage(record) },
                    onReuseSeed = {
                        onUpdateState {
                            it.copy(
                                seedText = record.seed.takeIf { s -> s >= 0 }?.toString().orEmpty(),
                                seedLocked = record.seed >= 0,
                            )
                        }
                        Toast.makeText(context, "Semilla ${record.seed} fijada", Toast.LENGTH_SHORT).show()
                    },
                    onSendToChat = { onSendToChat(record) },
                )
            }

            Text(
                text = stringResource(R.string.image_studio_attribution),
                style = MaterialTheme.typography.labelSmall,
                color = extra.mutedText,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
            )
        }

        // Sticky bottom Generate CTA bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (studio.isGenerating) {
                    Button(
                        onClick = onCancel,
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag("image_stop_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = StatusError, contentColor = Color.White),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Icon(Icons.Outlined.Stop, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.image_studio_stop_cta))
                    }
                    OutlinedButton(
                        onClick = onEnqueueOnly,
                        enabled = studio.selectedModelId != null && studio.prompt.isNotBlank(),
                        modifier = Modifier
                            .height(52.dp)
                            .testTag("image_enqueue_button"),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Icon(Icons.Outlined.AddToQueue, contentDescription = "Añadir a la cola", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("+${studio.batchCount}")
                    }
                } else {
                    Button(
                        onClick = onGenerate,
                        enabled = studio.selectedModelId != null && studio.prompt.isNotBlank() && !studio.isImportingModel,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("image_generate_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = extra.onAccent),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (studio.batchCount > 1) "Generar lote (${studio.batchCount})"
                            else stringResource(R.string.image_studio_generate_cta),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }

    if (showMoreTools) {
        ModalBottomSheet(onDismissRequest = { showMoreTools = false }) {
            Column(modifier = Modifier.padding(bottom = 24.dp)) {
                Text(
                    "Creación y variaciones",
                    style = MaterialTheme.typography.labelLarge,
                    color = extra.accent,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
                ListItem(
                    leadingContent = { Icon(Icons.Outlined.Tune, contentDescription = null, tint = extra.accent) },
                    headlineContent = { Text("Mezclar prompts") },
                    supportingContent = { Text("Combina dos ideas o recetas con peso ajustable") },
                    modifier = Modifier
                        .clickable { showMoreTools = false; onOpenBlender() }
                        .testTag("image_open_blender_button"),
                )
                ListItem(
                    leadingContent = { Icon(Icons.Outlined.GridView, contentDescription = null, tint = extra.accent) },
                    headlineContent = { Text("Matriz X-Y") },
                    supportingContent = { Text("Compara CFG, pasos o modelos en hoja de contactos") },
                    modifier = Modifier
                        .clickable { showMoreTools = false; onOpenXYMatrix() }
                        .testTag("image_open_xy_matrix_button"),
                )
                ListItem(
                    leadingContent = { Icon(Icons.Outlined.MovieCreation, contentDescription = null, tint = extra.accent) },
                    headlineContent = { Text("Storyboard") },
                    supportingContent = { Text("Genera varias escenas manteniendo la semilla") },
                    modifier = Modifier
                        .clickable { showMoreTools = false; onOpenStoryboard() }
                        .testTag("image_open_storyboard_button"),
                )
                ListItem(
                    leadingContent = { Icon(Icons.Outlined.School, contentDescription = null, tint = extra.accent) },
                    headlineContent = { Text("Ficha de estudio") },
                    supportingContent = { Text("Prompt optimizado para diagramas e infografías") },
                    modifier = Modifier
                        .clickable { showMoreTools = false; onOpenStudyCard() }
                        .testTag("image_open_study_card_button"),
                )
                ListItem(
                    leadingContent = { Icon(Icons.Outlined.Shuffle, contentDescription = null, tint = extra.accent) },
                    headlineContent = { Text("Idea aleatoria") },
                    supportingContent = { Text("Rellena un prompt creativo al instante") },
                    modifier = Modifier
                        .clickable { showMoreTools = false; onRandomIdea() }
                        .testTag("image_random_idea_button"),
                )
                Text(
                    "Importar",
                    style = MaterialTheme.typography.labelLarge,
                    color = extra.accent,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
                ListItem(
                    leadingContent = { Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, tint = extra.accent) },
                    headlineContent = { Text("Leer metadatos PNG") },
                    supportingContent = { Text("Recupera prompt, pasos, CFG y semilla desde un PNG") },
                    modifier = Modifier
                        .clickable { showMoreTools = false; onImportPngMeta() }
                        .testTag("image_import_png_meta_button"),
                )
                if (hasLlmModel) {
                    ListItem(
                        leadingContent = { Icon(Icons.Outlined.ImageSearch, contentDescription = null, tint = extra.accent) },
                        headlineContent = { Text("Foto → Prompt") },
                        supportingContent = { Text("Describe una imagen usando tu modelo de visión") },
                        modifier = Modifier
                            .clickable { showMoreTools = false; onDescribePhotoToPrompt() }
                            .testTag("image_vision_to_prompt_button"),
                    )
                }
            }
        }
    }
}