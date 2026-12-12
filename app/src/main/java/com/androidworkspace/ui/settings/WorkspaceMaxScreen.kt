package com.androidworkspace.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.androidworkspace.service.EngineType
import com.androidworkspace.ui.chat.TwoLineMenuIcon
import com.androidworkspace.ui.terminal.AlpineQuickCommand
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceMaxScreen(
    settingsViewModel: SettingsViewModel,
    isDrawerOpen: Boolean = false,
    onOpenDrawer: (() -> Unit)? = null,
    onOpenAlpineCommand: (AlpineQuickCommand) -> Unit = {},
    openOpenCodeLogin: Boolean = false,
    onOpenCodeLoginHandled: () -> Unit = {},
    openCodexLogin: Boolean = false,
    onOpenCodexLoginHandled: () -> Unit = {},
    onSwitchToChatWithPill: (String) -> Unit = {},
    onStartOpenCodeBrowserSignIn: () -> Unit = {},
    onStartCodexBrowserSignIn: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val workspaceMaxEnabled by settingsViewModel.workspaceMaxEnabled.collectAsState()
    val selectedEngine by settingsViewModel.selectedEngine.collectAsState()
    val openCodeModel by settingsViewModel.openCodeModel.collectAsState()
    val openCodeInstallState by settingsViewModel.openCodeInstallState.collectAsState()
    val openCodeAuthEntries by settingsViewModel.openCodeAuthEntries.collectAsState()
    val codexModel by settingsViewModel.codexModel.collectAsState()
    val codexInstallState by settingsViewModel.codexInstallState.collectAsState()
    val codexAuthPreview by settingsViewModel.codexAuthPreview.collectAsState()

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                settingsViewModel.refreshOpenCodeStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        settingsViewModel.refreshOpenCodeStatus()
    }

    var showOpenCodeLoginScreen by rememberSaveable { mutableStateOf(false) }
    var showCodexLoginScreen by rememberSaveable { mutableStateOf(false) }
    var showPostInstallSheet by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(openOpenCodeLogin) {
        if (openOpenCodeLogin) {
            showOpenCodeLoginScreen = true
            onOpenCodeLoginHandled()
        }
    }

    LaunchedEffect(openCodexLogin) {
        if (openCodexLogin) {
            showCodexLoginScreen = true
            onOpenCodexLoginHandled()
        }
    }

    if (showCodexLoginScreen) {
        BackHandler(enabled = !isDrawerOpen) { showCodexLoginScreen = false }
        CodexLoginScreen(
            codexInstallState = codexInstallState,
            authPreview = codexAuthPreview,
            codexModel = codexModel,
            onBack = { showCodexLoginScreen = false },
            onRefresh = { settingsViewModel.refreshOpenCodeStatus() },
            onInstallCodex = { settingsViewModel.installCodex() },
            onStartBrowserSignIn = {
                showCodexLoginScreen = false
                onStartCodexBrowserSignIn()
            },
            onSaveApiKey = { apiKey, onResult ->
                settingsViewModel.saveCodexApiKey(apiKey, onResult)
            },
            onClearAuth = { onResult ->
                settingsViewModel.clearCodexAuth(onResult)
            },
            onApiKeyVerified = {
                showCodexLoginScreen = false
                settingsViewModel.selectEngine(EngineType.CODEX)
                onSwitchToChatWithPill("Switched to Codex API")
            },
            modifier = modifier
        )
        return
    }

    if (showOpenCodeLoginScreen) {
        BackHandler(enabled = !isDrawerOpen) { showOpenCodeLoginScreen = false }
        OpenCodeLoginScreen(
            openCodeInstallState = openCodeInstallState,
            authEntries = openCodeAuthEntries,
            openCodeModel = openCodeModel,
            onBack = { showOpenCodeLoginScreen = false },
            onRefresh = { settingsViewModel.refreshOpenCodeStatus() },
            onInstallOpenCode = { settingsViewModel.installOpenCode() },
            onSaveApiKey = { providerId, apiKey, onResult ->
                settingsViewModel.saveOpenCodeApiKey(providerId, apiKey, onResult)
            },
            onRemoveProvider = { providerId, onResult ->
                settingsViewModel.removeOpenCodeProvider(providerId, onResult)
            },
            onClearAllProviders = { onResult ->
                settingsViewModel.clearAllOpenCodeProviders(onResult)
            },
            onOpenTerminalAuth = {
                showOpenCodeLoginScreen = false
                onOpenAlpineCommand(AlpineQuickCommand.OPENCODE_AUTH)
            },
            modifier = modifier
        )
        return
    }

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.union(WindowInsets.displayCutout),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Workspace Max",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    if (onOpenDrawer != null) {
                        TwoLineMenuIcon(onClick = onOpenDrawer)
                    }
                },
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            WorkspaceMaxSection(
                workspaceMaxEnabled = workspaceMaxEnabled,
                selectedEngine = selectedEngine,
                openCodeModel = openCodeModel,
                openCodeInstallState = openCodeInstallState,
                onToggleWorkspaceMax = { settingsViewModel.setWorkspaceMaxEnabled(it) },
                onSelectEngine = { settingsViewModel.selectEngine(it) },
                onOpenCodeModelChange = { settingsViewModel.setOpenCodeModel(it) },
                onInstallOpenCode = {
                    settingsViewModel.installOpenCode { success ->
                        if (success) {
                            showPostInstallSheet = true
                        } else {
                            scope.launch {
                                snackbarHostState.showSnackbar("OpenCode installation failed")
                            }
                        }
                    }
                },
                onUninstallOpenCode = {
                    settingsViewModel.uninstallOpenCode {
                        scope.launch {
                            snackbarHostState.showSnackbar("OpenCode runtime removed")
                        }
                    }
                },
                onOpenAlpineCommand = onOpenAlpineCommand,
                onOpenOpenCodeLogin = { showOpenCodeLoginScreen = true },
                openCodeAuthCount = openCodeAuthEntries.size,
                codexModel = codexModel,
                codexInstallState = codexInstallState,
                codexAuthPreview = codexAuthPreview,
                onCodexModelChange = { settingsViewModel.setCodexModel(it) },
                onInstallCodex = {
                    settingsViewModel.installCodex { success ->
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                if (success) "Codex CLI installed" else "Codex installation failed"
                            )
                        }
                    }
                },
                onUninstallCodex = {
                    settingsViewModel.uninstallCodex {
                        scope.launch { snackbarHostState.showSnackbar("Codex CLI removed") }
                    }
                },
                onSaveCodexApiKey = { key, onResult -> settingsViewModel.saveCodexApiKey(key, onResult) },
                onClearCodexAuth = { onResult -> settingsViewModel.clearCodexAuth(onResult) },
                onOpenCodexLogin = { showCodexLoginScreen = true }
            )

            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showPostInstallSheet) {
        OpenCodePostInstallSheet(
            onDismiss = { showPostInstallSheet = false },
            onChooseGuestMode = {
                showPostInstallSheet = false
                settingsViewModel.selectEngine(EngineType.OPENCODE)
                onSwitchToChatWithPill("Switched to OpenCode Guest mode")
            },
            onChooseBrowserSignIn = {
                showPostInstallSheet = false
                onStartOpenCodeBrowserSignIn()
            },
            onVerifyAndSaveApiKey = { providerId, apiKey, onResult ->
                settingsViewModel.verifyAndSaveOpenCodeApiKey(providerId, apiKey, onResult)
            },
            onApiKeyVerified = { providerDisplayName ->
                showPostInstallSheet = false
                settingsViewModel.selectEngine(EngineType.OPENCODE)
                onSwitchToChatWithPill("Switched to OpenCode $providerDisplayName")
            }
        )
    }
}
