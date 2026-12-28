package com.androidworkspace.ui.settings

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.androidworkspace.runtime.CopilotAuthManager
import com.androidworkspace.runtime.CopilotInstallState
import com.androidworkspace.service.ChatLogger
import com.androidworkspace.service.EngineType
import com.androidworkspace.service.LogLevel
import com.androidworkspace.ui.components.EngineLogo
import com.androidworkspace.ui.components.InAppCliAuthSheet
import com.androidworkspace.ui.theme.AgyMotion
import com.androidworkspace.ui.theme.LocalIsDarkTheme
import com.androidworkspace.ui.theme.semanticSuccessColor
import kotlinx.coroutines.launch

private tailrec fun Context.findCopilotActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findCopilotActivity()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CopilotLoginScreen(
    copilotInstallState: CopilotInstallState,
    authPreview: String?,
    copilotModel: String,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onInstallCopilot: () -> Unit,
    onStartBrowserSignIn: () -> Unit,
    onSaveToken: (token: String, onResult: (Result<Unit>) -> Unit) -> Unit,
    onClearAuth: (onResult: (Result<Unit>) -> Unit) -> Unit,
    onAuthVerified: () -> Unit,
    onBrowserAuthSuccess: () -> Unit = onAuthVerified,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val chatLogger = remember(context) { ChatLogger.getInstance(context) }
    val focusManager = LocalFocusManager.current
    val isDark = LocalIsDarkTheme.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    var showInAppBrowserAuth by rememberSaveable { mutableStateOf(false) }

    // Apply FLAG_SECURE while entering or viewing GitHub Copilot tokens.
    DisposableEffect(Unit) {
        val window = context.findCopilotActivity()?.window
        val hadSecureFlag = window != null &&
            (window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
        if (window != null && !hadSecureFlag) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (window != null && !hadSecureFlag) {
                window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    LaunchedEffect(Unit) {
        chatLogger.logCopilot(
            "CopilotLoginScreen opened",
            "installState=${copilotInstallState::class.simpleName}, hasAuthPreview=${!authPreview.isNullOrBlank()}, model=${copilotModel.ifBlank { "(default)" }}"
        )
        onRefresh()
    }

    var tokenInput by remember { mutableStateOf("") }
    var isTokenVisible by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var tokenError by rememberSaveable { mutableStateOf<String?>(null) }

    val isCopilotReady = copilotInstallState is CopilotInstallState.Ready

    if (showInAppBrowserAuth) {
        InAppCliAuthSheet(
            engine = EngineType.COPILOT,
            onDismiss = {
                chatLogger.logCopilot("In-app Copilot browser auth dismissed")
                showInAppBrowserAuth = false
            },
            onAuthCompleted = {
                chatLogger.logCopilot("In-app Copilot browser auth completed")
                showInAppBrowserAuth = false
                onRefresh()
                onBrowserAuthSuccess()
            },
            onOpenTerminalFallback = {
                chatLogger.logCopilot("User switched from in-app Copilot auth to Terminal fallback")
                showInAppBrowserAuth = false
                onStartBrowserSignIn()
            }
        )
    }

    fun submitToken() {
        val validToken = CopilotAuthManager.normalizeAndValidateToken(tokenInput)
        if (validToken == null) {
            chatLogger.logCopilot(
                "Copilot token rejected by local validation",
                "rawLen=${tokenInput.trim().length}",
                LogLevel.WARN
            )
            tokenError = "Enter a valid GitHub token (10–512 characters, no spaces or line breaks)."
            return
        }
        chatLogger.logCopilot("Submitting Copilot PAT token from CopilotLoginScreen", "len=${validToken.length}")
        focusManager.clearFocus()
        tokenError = null
        isSaving = true
        onSaveToken(validToken) { result ->
            isSaving = false
            result.onSuccess {
                chatLogger.logCopilot("CopilotLoginScreen: PAT token verified & saved")
                tokenInput = ""
                isTokenVisible = false
                onAuthVerified()
            }.onFailure { err ->
                chatLogger.logCopilot(
                    "CopilotLoginScreen: PAT token verification failed",
                    err.message,
                    LogLevel.ERROR
                )
                tokenError = err.message ?: "Failed to verify GitHub Copilot credentials."
            }
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.union(WindowInsets.displayCutout),
        topBar = {
            TopAppBar(
                windowInsets = TopAppBarDefaults.windowInsets.union(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
                ),
                title = {
                    Text(
                        text = "GitHub Copilot Sign In",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh auth status"
                        )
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
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .animateContentSize(animationSpec = AgyMotion.cardMorphIntSize()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Copilot CLI install banner
            AnimatedVisibility(
                visible = !isCopilotReady,
                enter = fadeIn(AgyMotion.subtleFadeSpec()) + expandVertically(AgyMotion.cardMorphIntSize()),
                exit = fadeOut(AgyMotion.subtleFadeSpec()) + shrinkVertically(AgyMotion.cardMorphIntSize())
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = when (copilotInstallState) {
                                    is CopilotInstallState.Downloading -> "Downloading Copilot CLI..."
                                    is CopilotInstallState.Extracting -> "Extracting Copilot CLI..."
                                    is CopilotInstallState.Error -> "Copilot installation issue"
                                    else -> "Copilot CLI not installed yet"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        Text(
                            text = when (copilotInstallState) {
                                is CopilotInstallState.Downloading -> copilotInstallState.phaseLabel
                                is CopilotInstallState.Extracting -> copilotInstallState.statusLabel
                                is CopilotInstallState.Error -> copilotInstallState.message
                                else -> "Install the GitHub Copilot CLI runtime to use GitHub sign-in or run prompts. You can also save a GitHub token below."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        when (copilotInstallState) {
                            is CopilotInstallState.Downloading -> {
                                LinearProgressIndicator(
                                    progress = { copilotInstallState.progress },
                                    strokeCap = StrokeCap.Round,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            is CopilotInstallState.Extracting -> {
                                LinearProgressIndicator(
                                    progress = { copilotInstallState.progress },
                                    strokeCap = StrokeCap.Round,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            else -> {
                                Button(
                                    onClick = onInstallCopilot,
                                    shape = CircleShape,
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CloudDownload,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Install Copilot")
                                }
                            }
                        }
                    }
                }
            }

            // 2. Auth status card
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = if (!authPreview.isNullOrBlank()) Icons.Default.CheckCircle else Icons.Default.Lock,
                        contentDescription = null,
                        tint = if (!authPreview.isNullOrBlank()) {
                            semanticSuccessColor(isDark)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (!authPreview.isNullOrBlank()) "Signed in" else "Not signed in",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (!authPreview.isNullOrBlank()) {
                                authPreview
                            } else {
                                "Sign in with GitHub or save a fine-grained PAT with Copilot Requests"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = if (!authPreview.isNullOrBlank()) FontFamily.Monospace else FontFamily.Default,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!authPreview.isNullOrBlank()) {
                        IconButton(
                            onClick = {
                                onClearAuth { res ->
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            if (res.isSuccess) "Signed out of GitHub Copilot"
                                            else (res.exceptionOrNull()?.message ?: "Failed to clear credentials")
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Sign out",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            // 3. GitHub Device OAuth Sign In
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        EngineLogo(
                            engine = EngineType.COPILOT,
                            size = 24.dp,
                            contentDescription = null
                        )
                        Text(
                            text = "Sign In with GitHub",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = "Opens GitHub device authorization in your browser to link your GitHub Copilot subscription (Free, Pro, Business, or Enterprise).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (isCopilotReady) {
                        Button(
                            onClick = { showInAppBrowserAuth = true },
                            enabled = !isSaving,
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.OpenInBrowser,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Sign In via GitHub")
                        }
                    } else {
                        FilledTonalButton(
                            onClick = { showInAppBrowserAuth = true },
                            enabled = false,
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.OpenInBrowser,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Install Copilot first")
                        }
                    }
                }
            }

            // 4. Fine-grained GitHub Token Sign In
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Key,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Or Connect with GitHub Token",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = "Paste a fine-grained GitHub PAT with the \"Copilot Requests\" permission. Stored securely in ~/.copilot/token.json (0600).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedTextField(
                        value = tokenInput,
                        onValueChange = {
                            tokenInput = it
                            tokenError = null
                        },
                        enabled = !isSaving,
                        label = { Text("GitHub Personal Access Token") },
                        placeholder = { Text("github_pat_... or ghp_...") },
                        singleLine = true,
                        isError = tokenError != null,
                        supportingText = tokenError?.let { msg -> { Text(msg) } },
                        visualTransformation = if (isTokenVisible) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { submitToken() }),
                        trailingIcon = {
                            Row {
                                if (tokenInput.isNotEmpty()) {
                                    IconButton(
                                        enabled = !isSaving,
                                        onClick = {
                                            tokenInput = ""
                                            tokenError = null
                                        }
                                    ) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear token")
                                    }
                                } else {
                                    IconButton(
                                        enabled = !isSaving,
                                        onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            val clipText = cm?.primaryClip
                                                ?.takeIf { it.itemCount > 0 }
                                                ?.getItemAt(0)
                                                ?.coerceToText(context)
                                                ?.toString()
                                            if (!clipText.isNullOrBlank()) {
                                                tokenInput = clipText.trim()
                                                tokenError = null
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Default.ContentPaste, contentDescription = "Paste token")
                                    }
                                }
                                IconButton(onClick = { isTokenVisible = !isTokenVisible }) {
                                    Icon(
                                        imageVector = if (isTokenVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = if (isTokenVisible) "Hide token" else "Show token"
                                    )
                                }
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    FilledTonalButton(
                        onClick = { submitToken() },
                        enabled = !isSaving && tokenInput.isNotBlank(),
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isSaving) "Verifying..." else "Verify & Save Token")
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (copilotModel.isNotBlank()) {
                            "Active Copilot model: $copilotModel. Screen capture is disabled here for your security."
                        } else {
                            "Tip: Choose a Copilot model (e.g. claude-sonnet-4.5 or gpt-5) in the Engine Hub or model selector. Screen capture is disabled here."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (isCopilotReady) {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextButton(
                        onClick = onStartBrowserSignIn,
                        enabled = !isSaving,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Terminal,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Terminal Login (Fallback)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
