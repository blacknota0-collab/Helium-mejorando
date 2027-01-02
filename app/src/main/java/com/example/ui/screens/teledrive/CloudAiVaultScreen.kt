package com.example.ui.screens.teledrive

import com.example.ui.viewmodel.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.ai.cloud.AiFallbackRouter
import com.example.data.ai.cloud.CloudAiProvider
import com.example.data.ai.cloud.CloudChatMessage
import com.example.data.security.AppSecurityGuard
import com.example.data.security.NetworkShield
import com.example.data.teledrive.TeleDriveVault
import com.example.ui.screens.video.encontrarActivity
import com.example.ui.viewmodel.ChatLocalViewModel
import com.example.ui.viewmodel.runLocalAiForRouter
import kotlinx.coroutines.launch

/**
 * Standalone encrypted Cloud AI Keys Vault screen opened from Herramientas.
 * Lets users manage & test all 8 cloud AI provider keys used by the individual
 * `IA · ...` agents and the `Consejo IA (Nube)` group chat.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudAiVaultScreen(
    hasLocalModel: Boolean,
    viewModel: ChatLocalViewModel,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val vault = remember(context) { TeleDriveVault(context.applicationContext) }
    val router = remember { AiFallbackRouter.shared }

    var vaultState by remember { mutableStateOf(vault.loadSnapshot()) }
    var cooldowns by remember { mutableStateOf(router.cooldownSnapshot()) }
    var testingProvider by remember { mutableStateOf<CloudAiProvider?>(null) }
    var testFeedback by remember { mutableStateOf<String?>(null) }
    var routerRunning by remember { mutableStateOf(false) }
    var routerAnswer by remember { mutableStateOf<String?>(null) }
    var routerEngineLabel by remember { mutableStateOf<String?>(null) }
    var routerAttempts by remember { mutableStateOf<List<String>>(emptyList()) }

    // Always protect API keys from screenshots & Recents previews.
    DisposableEffect(Unit) {
        val window = context.encontrarActivity()?.window
        AppSecurityGuard.applyScreenShield(window, true)
        onDispose { AppSecurityGuard.applyScreenShield(window, false) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Claves IA Nube") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("cloud_ai_vault_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Las claves se guardan cifradas en Keystore y alimentan a cada agente individual (IA · Groq, IA · Gemini, etc.) y al grupo «Consejo IA (Nube)» en tus Chats.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TeleDriveCloudAiTab(
                vault = vaultState,
                cooldowns = cooldowns,
                testingProvider = testingProvider,
                testFeedback = testFeedback,
                routerRunning = routerRunning,
                routerAnswer = routerAnswer,
                routerEngineLabel = routerEngineLabel,
                routerAttempts = routerAttempts,
                hasLocalModel = hasLocalModel,
                onSaveKey = { provider, rawKey, model ->
                    runCatching {
                        if (rawKey.isNotBlank()) vault.saveProviderKey(provider, rawKey)
                        vault.setProviderModel(provider, model)
                    }.onSuccess {
                        vaultState = vault.loadSnapshot()
                        testFeedback = "${provider.displayName} guardado cifrado en Keystore."
                    }.onFailure { testFeedback = NetworkShield.scrubSensitiveTokens(it.message ?: "Error al guardar.") }
                },
                onRemoveKey = { provider ->
                    vault.removeProviderKey(provider)
                    router.clearCooldown(provider)
                    vaultState = vault.loadSnapshot()
                    cooldowns = router.cooldownSnapshot()
                    testFeedback = "Clave de ${provider.displayName} eliminada."
                },
                onToggleEnabled = { provider, enabled ->
                    vault.setProviderEnabled(provider, enabled)
                    vaultState = vault.loadSnapshot()
                },
                onPingProvider = { provider ->
                    val key = vault.getProviderKey(provider) ?: return@TeleDriveCloudAiTab
                    val model = vaultState.providerModels[provider] ?: provider.defaultModel
                    testingProvider = provider
                    testFeedback = null
                    scope.launch {
                        val res = router.testProvider(provider, key, model)
                        testingProvider = null
                        cooldowns = router.cooldownSnapshot()
                        testFeedback = res.fold(
                            onSuccess = { "${provider.displayName} OK ($model): $it" },
                            onFailure = { "${provider.displayName}: ${NetworkShield.scrubSensitiveTokens(it.message.orEmpty())}" },
                        )
                    }
                },
                onClearCooldown = { provider ->
                    router.clearCooldown(provider)
                    cooldowns = router.cooldownSnapshot()
                },
                onRunFallbackPrompt = { prompt ->
                    routerRunning = true
                    routerAnswer = null
                    routerEngineLabel = null
                    routerAttempts = emptyList()
                    scope.launch {
                        val res = router.completeWithFallback(
                            providerOrder = vaultState.providerOrder,
                            keyLookup = { p -> vault.getProviderKey(p) },
                            enabledLookup = { p -> vaultState.providerEnabled[p] ?: true },
                            modelLookup = { p -> vaultState.providerModels[p] ?: p.defaultModel },
                            systemPrompt = "Responde de forma clara, breve y en español.",
                            messages = listOf(CloudChatMessage(role = "user", content = prompt)),
                            localFallback = if (hasLocalModel) { { sys, usr -> viewModel.runLocalAiForRouter(sys, usr) } } else null,
                        )
                        routerRunning = false
                        cooldowns = router.cooldownSnapshot()
                        res.onSuccess { out ->
                            routerAnswer = out.text
                            routerEngineLabel = out.engineLabel
                            routerAttempts = out.attemptsSummary
                        }.onFailure { testFeedback = NetworkShield.scrubSensitiveTokens(it.message ?: "Sin respuesta.") }
                    }
                },
            )
        }
    }
}
