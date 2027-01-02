package com.example.ui.screens.search

import com.example.ui.viewmodel.*
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Https
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.search.BuscadorWebSeguro
import com.example.data.search.SafePageContent
import com.example.data.search.SafeSearchResponse
import com.example.data.search.SearchEngineProvider
import com.example.data.search.SearchResultItem
import com.example.data.security.NetworkShield
import com.example.data.security.SafetyRiskLevel
import com.example.data.security.WebSafetyGuard
import com.example.data.util.AppUtils
import com.example.data.video.VideoSecurityPolicy
import com.example.ui.theme.LocalChatColors
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.askLocalAiAboutWebPage
import kotlinx.coroutines.launch

@Composable
fun SafeSearchView(
    hasLlmModel: Boolean,
    viewModel: ChatLocalViewModel,
    onBack: () -> Unit,
) {
    SafeSearchScreen(
        hasLlmModel = hasLlmModel,
        onAskLocalAi = { question, pageText, domain ->
            viewModel.askLocalAiAboutWebPage(question, pageText, domain)
        },
        onBack = onBack,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SafeSearchScreen(
    hasLlmModel: Boolean,
    onAskLocalAi: suspend (question: String, pageText: String, domain: String) -> Result<String>,
    onBack: () -> Unit,
) {
    val extra = LocalChatColors.current
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val buscador = remember { BuscadorWebSeguro() }

    var query by remember { mutableStateOf("") }
    var provider by remember { mutableStateOf(SearchEngineProvider.WEB_DDG) }
    var isSearching by remember { mutableStateOf(false) }
    var response by remember { mutableStateOf<SafeSearchResponse?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showShieldInfo by remember { mutableStateOf(false) }

    var isReadingPage by remember { mutableStateOf(false) }
    var readingUrl by remember { mutableStateOf<String?>(null) }
    var openedPage by remember { mutableStateOf<SafePageContent?>(null) }
    var readError by remember { mutableStateOf<String?>(null) }
    var pendingExternalItem by remember { mutableStateOf<SearchResultItem?>(null) }

    fun executeSearch(targetProvider: SearchEngineProvider = provider) {
        val clean = query.trim()
        if (clean.isEmpty() || isSearching) return
        keyboard?.hide()
        provider = targetProvider
        errorMsg = null
        scope.launch {
            isSearching = true
            val res = buscador.buscar(clean, targetProvider)
            isSearching = false
            res.onSuccess { data ->
                response = data
            }.onFailure { err ->
                errorMsg = NetworkShield.scrubSensitiveTokens(
                    err.message ?: "No se pudo completar la búsqueda segura.",
                )
            }
        }
    }

    fun openSafeReader(item: SearchResultItem) {
        readingUrl = item.url
        readError = null
        openedPage = null
        scope.launch {
            isReadingPage = true
            val res = buscador.leerPaginaSegura(item.url)
            isReadingPage = false
            res.onSuccess { page ->
                openedPage = page
            }.onFailure { err ->
                readError = NetworkShield.scrubSensitiveTokens(
                    err.message ?: "No se pudo leer la página de forma segura.",
                )
            }
        }
    }

    fun launchExternalBrowser(url: String) {
        if (!VideoSecurityPolicy.isSafeHttpsUrl(url) || WebSafetyGuard.isDangerousDownloadUrl(url)) {
            Toast.makeText(context, "Enlace bloqueado por seguridad.", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(context, "No se encontró un navegador compatible.", Toast.LENGTH_SHORT).show()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("safe_search_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.back_content_desc),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.safe_search_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.safe_search_subtitle),
                    style = MaterialTheme.typography.labelSmall,
                    color = extra.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = { showShieldInfo = true },
                modifier = Modifier.testTag("safe_search_shield_info_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Shield,
                    contentDescription = "Detalles del escudo de seguridad",
                    tint = extra.accent,
                )
            }
        }

        // Search input + provider chips
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    errorMsg = null
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("safe_search_input"),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                placeholder = {
                    Text(
                        stringResource(R.string.safe_search_placeholder),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(Icons.Outlined.Search, contentDescription = null)
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = {
                            query = ""
                            errorMsg = null
                        }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Limpiar búsqueda")
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { executeSearch() }),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SearchEngineProvider.entries.forEach { option ->
                        FilterChip(
                            selected = provider == option,
                            onClick = {
                                provider = option
                                if (query.isNotBlank()) executeSearch(option)
                            },
                            label = {
                                Text(
                                    option.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = extra.accentSoft,
                                selectedLabelColor = extra.accent,
                            ),
                            modifier = Modifier.testTag("safe_search_provider_${option.name.lowercase()}"),
                        )
                    }
                }
            }

            Button(
                onClick = { executeSearch() },
                enabled = !isSearching && query.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = extra.accent,
                    contentColor = extra.onAccent,
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("safe_search_submit_button"),
            ) {
                if (isSearching) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = extra.onAccent,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Buscando con escudo activo…")
                } else {
                    Icon(Icons.Outlined.TravelExplore, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.safe_search_cta))
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Results area
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            errorMsg?.let { err ->
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Outlined.WarningAmber, null, tint = MaterialTheme.colorScheme.error)
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { executeSearch(provider) }) {
                                    Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Reintentar")
                                }
                                if (provider == SearchEngineProvider.WEB_DDG) {
                                    TextButton(onClick = { executeSearch(SearchEngineProvider.WIKIPEDIA_ES) }) {
                                        Text("Probar Wikipedia ES")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val currentResponse = response
            if (currentResponse != null) {
                if (currentResponse.blockedLinksCount > 0 ||
                    currentResponse.sanitizedItemsCount > 0 ||
                    currentResponse.suspiciousItemsCount > 0
                ) {
                    item {
                        SecuritySummaryBanner(
                            blocked = currentResponse.blockedLinksCount,
                            sanitized = currentResponse.sanitizedItemsCount,
                            suspicious = currentResponse.suspiciousItemsCount,
                        )
                    }
                }

                if (currentResponse.items.isEmpty() && errorMsg == null) {
                    item {
                        EmptySearchMessage(
                            title = "Sin resultados seguros",
                            body = "No aparecieron enlaces compatibles con la búsqueda \"${currentResponse.query}\". Prueba otros términos o cambia a Wikipedia ES.",
                        )
                    }
                } else {
                    items(currentResponse.items, key = { it.url }) { item ->
                        SearchResultCard(
                            item = item,
                            onReadSafe = { openSafeReader(item) },
                            onOpenExternal = {
                                if (item.riskLevel == SafetyRiskLevel.SUSPICIOUS) {
                                    pendingExternalItem = item
                                } else {
                                    launchExternalBrowser(item.url)
                                }
                            },
                        )
                    }
                }
            } else if (!isSearching && errorMsg == null) {
                item {
                    EmptySearchMessage(
                        title = stringResource(R.string.safe_search_empty_title),
                        body = stringResource(R.string.safe_search_empty_body),
                    )
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    // Safe Plain-Text Reader Bottom Sheet
    if (readingUrl != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = {
                readingUrl = null
                openedPage = null
                readError = null
            },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            SafeReaderSheetContent(
                isLoading = isReadingPage,
                page = openedPage,
                errorText = readError,
                hasLlmModel = hasLlmModel,
                onAskLocalAi = onAskLocalAi,
                onCopyClean = { text ->
                    AppUtils.copyToClipboard(context, "texto_seguro", text, "Texto limpio copiado")
                },
                onOpenExternal = { url -> launchExternalBrowser(url) },
                onClose = {
                    readingUrl = null
                    openedPage = null
                    readError = null
                },
            )
        }
    }

    pendingExternalItem?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingExternalItem = null },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.WarningAmber, null, tint = MaterialTheme.colorScheme.error)
                    Text("Enlace marcado como sospechoso")
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = item.dominio,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    )
                    item.securityFlags.forEach { flag ->
                        Text(
                            text = "• $flag",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Text(
                        text = "Te recomendamos usar \"Leer seguro\" para ver solo el texto limpio sin abrir scripts externos.",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.mutedText,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = item.url
                        pendingExternalItem = null
                        launchExternalBrowser(target)
                    },
                ) {
                    Text("Abrir igualmente")
                }
            },
            dismissButton = {
                Button(
                    onClick = {
                        pendingExternalItem = null
                        openSafeReader(item)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = extra.onAccent),
                ) {
                    Text("Leer seguro")
                }
            },
        )
    }

    if (showShieldInfo) {
        val metrics = remember { NetworkShield.snapshot() }
        AlertDialog(
            onDismissRequest = { showShieldInfo = false },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.Security, null, tint = extra.accent)
                    Text("Escudo de IP y APIs")
                }
            },
            text = {
                Text(
                    text = "• TLS 1.2/1.3 obligatorio en puertos 443 y 8443.\n" +
                        "• Validación DNS en el mismo socket para evitar desvíos hacia IPs privadas o locales.\n" +
                        "• Sin cookies, sin caché en disco y con cabeceras de privacidad (DNT/GPC).\n" +
                        "• Lista blanca estricta de servidores en las APIs de búsqueda y límite de peticiones por minuto.\n" +
                        "• Limpieza automática de claves o tokens en mensajes de error.\n\n" +
                        "Estado en esta sesión:\n" +
                        "• Peticiones verificadas: ${metrics.totalVerifiedRequests}\n" +
                        "• Hosts/IPs bloqueados: ${metrics.blockedHosts}\n" +
                        "• Redirecciones bloqueadas: ${metrics.blockedRedirects}\n" +
                        "• Límites de ritmo activados: ${metrics.rateLimited}",
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                TextButton(onClick = { showShieldInfo = false }) {
                    Text("Entendido")
                }
            },
        )
    }
}

@Composable
private fun SecuritySummaryBanner(
    blocked: Int,
    sanitized: Int,
    suspicious: Int,
) {
    val extra = LocalChatColors.current
    val isWarn = suspicious > 0
    val bg = if (isWarn) MaterialTheme.colorScheme.error.copy(alpha = 0.12f) else extra.accentSoft
    val fg = if (isWarn) MaterialTheme.colorScheme.error else extra.accent
    val summary = buildList {
        if (blocked > 0) add("$blocked enlaces bloqueados")
        if (sanitized > 0) add("$sanitized limpiados")
        if (suspicious > 0) add("$suspicious sospechosos")
    }.joinToString(" · ")

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (isWarn) Icons.Outlined.WarningAmber else Icons.Outlined.Shield,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "Escudo activo: $summary",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = fg,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchResultCard(
    item: SearchResultItem,
    onReadSafe: () -> Unit,
    onOpenExternal: () -> Unit,
) {
    val extra = LocalChatColors.current
    val borderColor = if (item.riskLevel == SafetyRiskLevel.SUSPICIOUS) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
    } else {
        extra.border
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onReadSafe)
            .testTag("safe_search_result_card"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Https,
                    contentDescription = "HTTPS",
                    tint = if (item.isPunycode) MaterialTheme.colorScheme.error else extra.accent,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = item.dominio,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (item.isPunycode) MaterialTheme.colorScheme.error else extra.mutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (item.riskLevel != SafetyRiskLevel.SAFE) {
                    val isSusp = item.riskLevel == SafetyRiskLevel.SUSPICIOUS
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSusp) MaterialTheme.colorScheme.error.copy(alpha = 0.14f) else extra.accentSoft,
                    ) {
                        Text(
                            text = if (isSusp) "Revisar" else "Limpiado",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSusp) MaterialTheme.colorScheme.error else extra.accent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            Text(
                text = item.titulo,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            if (item.resumen.isNotBlank()) {
                Text(
                    text = item.resumen,
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.mutedText,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (item.securityFlags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    item.securityFlags.take(2).forEach { flag ->
                        Text(
                            text = "• $flag",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (item.riskLevel == SafetyRiskLevel.SUSPICIOUS) {
                                MaterialTheme.colorScheme.error
                            } else {
                                extra.accent
                            },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onReadSafe,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Outlined.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Leer seguro", maxLines = 1)
                }
                TextButton(
                    onClick = onOpenExternal,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = "Abrir en navegador", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Abrir")
                }
            }
        }
    }
}

@Composable
private fun SafeReaderSheetContent(
    isLoading: Boolean,
    page: SafePageContent?,
    errorText: String?,
    hasLlmModel: Boolean,
    onAskLocalAi: suspend (question: String, pageText: String, domain: String) -> Result<String>,
    onCopyClean: (String) -> Unit,
    onOpenExternal: (String) -> Unit,
    onClose: () -> Unit,
) {
    val extra = LocalChatColors.current
    val scope = rememberCoroutineScope()
    var aiQuestion by remember { mutableStateOf("") }
    var aiAnswer by remember { mutableStateOf<String?>(null) }
    var aiError by remember { mutableStateOf<String?>(null) }
    var isAskingAi by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 260.dp, max = 620.dp)
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when {
            isLoading -> {
                Box(
                    modifier = Modifier.fillMaxWidth().height(200.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(color = extra.accent)
                        Text(
                            text = "Extrayendo texto limpio sin scripts ni rastreadores…",
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.mutedText,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            errorText != null -> {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = errorText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        TextButton(onClick = onClose) { Text("Cerrar") }
                    }
                }
            }
            page != null -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = page.titulo,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${page.dominio} · Solo texto seguro",
                            style = MaterialTheme.typography.labelSmall,
                            color = extra.mutedText,
                        )
                    }
                    IconButton(onClick = { onCopyClean(page.textoLimpio) }) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Copiar texto limpio")
                    }
                }

                if (page.hiddenElementsRemoved > 0 || page.report.flags.isNotEmpty()) {
                    val isSusp = page.report.riskLevel == SafetyRiskLevel.SUSPICIOUS
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSusp) MaterialTheme.colorScheme.error.copy(alpha = 0.12f) else extra.accentSoft,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = if (isSusp) {
                                    "Alerta: se detectó y aisló texto sospechoso de manipulación."
                                } else {
                                    "Página limpia (${page.hiddenElementsRemoved} elementos ocultos/scripts quitados)."
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isSusp) MaterialTheme.colorScheme.error else extra.accent,
                            )
                            page.report.flags.take(3).forEach { flag ->
                                Text(
                                    text = "• $flag",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSusp) MaterialTheme.colorScheme.error else extra.mutedText,
                                )
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Guarded local AI panel
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(Icons.Outlined.AutoAwesome, null, tint = extra.accent, modifier = Modifier.size(16.dp))
                                Text(
                                    text = "IA local aislada (datos protegidos)",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = extra.accent,
                                )
                            }
                            if (hasLlmModel) {
                                OutlinedTextField(
                                    value = aiQuestion,
                                    onValueChange = { aiQuestion = it },
                                    singleLine = true,
                                    placeholder = { Text("Ej. Resume en 3 puntos o pregunta algo…") },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Button(
                                    onClick = {
                                        if (isAskingAi) return@Button
                                        aiError = null
                                        scope.launch {
                                            isAskingAi = true
                                            val res = onAskLocalAi(aiQuestion, page.textoLimpio, page.dominio)
                                            isAskingAi = false
                                            res.onSuccess { aiAnswer = it }
                                                .onFailure { aiError = it.message ?: "Error al consultar IA local." }
                                        }
                                    },
                                    enabled = !isAskingAi,
                                    colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = extra.onAccent),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    if (isAskingAi) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = extra.onAccent)
                                        Spacer(Modifier.width(8.dp))
                                        Text("Analizando de forma segura…")
                                    } else {
                                        Text(if (aiQuestion.isBlank()) "Resumir página con IA local" else "Preguntar a IA local")
                                    }
                                }
                                AnimatedVisibility(visible = aiAnswer != null) {
                                    Text(
                                        text = aiAnswer.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                aiError?.let { msg ->
                                    Text(text = msg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                }
                            } else {
                                Text(
                                    text = "Instala un modelo .litertlm en Tú → Modelos para resumir páginas sin salir de tu dispositivo.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extra.mutedText,
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = extra.border)

                    Text(
                        text = page.textoLimpio,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onOpenExternal(page.url) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Abrir original")
                    }
                    Button(
                        onClick = onClose,
                        colors = ButtonDefaults.buttonColors(containerColor = extra.accent, contentColor = extra.onAccent),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Listo")
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptySearchMessage(
    title: String,
    body: String,
) {
    val extra = LocalChatColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(extra.accentSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.TravelExplore,
                contentDescription = null,
                tint = extra.accent,
                modifier = Modifier.size(30.dp),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center,
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = extra.mutedText,
            textAlign = TextAlign.Center,
        )
    }
}
