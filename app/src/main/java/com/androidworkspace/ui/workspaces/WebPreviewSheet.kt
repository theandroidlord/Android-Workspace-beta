package com.androidworkspace.ui.workspaces

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TabletAndroid
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.androidworkspace.service.DetectedWebProject
import com.androidworkspace.service.FileOpener
import com.androidworkspace.service.WebDevServerState
import com.androidworkspace.service.WebServerStatus
import com.androidworkspace.ui.theme.AgyMotion
import com.androidworkspace.ui.theme.LocalIsDarkTheme
import com.androidworkspace.ui.theme.LocalReducedMotion
import com.androidworkspace.ui.theme.MonospaceFontFamily
import java.io.ByteArrayInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class PreviewViewport(val label: String, val widthDp: Int?) {
    MOBILE("Mobile", 390),
    TABLET("Tablet", 768),
    DESKTOP("Desktop", null)
}

private enum class ConsoleLogLevel {
    ERROR,
    WARNING,
    LOG,
    SERVER
}

private data class PreviewLogEntry(
    val level: ConsoleLogLevel,
    val tag: String,
    val message: String,
    val timestamp: String
)

private const val MAX_CONSOLE_ENTRIES = 200

/**
 * Checks whether [uri] is a local HTTP request targeting loopback (`127.0.0.1` or `localhost`).
 */
internal fun isAllowedLocalhostPreviewUri(uri: Uri?): Boolean {
    if (uri == null) return false
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
    val host = uri.host?.lowercase(Locale.ROOT) ?: return false
    return scheme == "http" && (host == "127.0.0.1" || host == "localhost")
}

private fun formatNowTime(): String =
    SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date())

private fun looksLikeErrorLog(line: String): Boolean {
    val lower = line.lowercase(Locale.ROOT)
    return lower.contains("error") ||
        lower.contains("exception") ||
        lower.contains("traceback") ||
        lower.contains("failed") ||
        lower.contains("eaddrinuse")
}

/**
 * Full-screen Material 3 Expressive Live Browser Preview sheet for local web projects.
 */
@Composable
fun WebPreviewSheet(
    serverState: WebDevServerState,
    detectedProject: DetectedWebProject?,
    onStart: (customCommand: String?, port: Int?) -> Unit,
    onStop: () -> Unit,
    onClearLogs: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val isDarkTheme = LocalIsDarkTheme.current

    var selectedViewport by rememberSaveable { mutableStateOf(PreviewViewport.MOBILE) }
    var isConsoleExpanded by rememberSaveable { mutableStateOf(false) }
    var showAdvancedOptions by rememberSaveable { mutableStateOf(false) }
    var customCommandInput by rememberSaveable(detectedProject?.command) {
        mutableStateOf("")
    }
    var customPortInput by rememberSaveable(detectedProject?.defaultPort) {
        mutableStateOf("")
    }

    var pageLoadProgress by remember { mutableIntStateOf(0) }
    var manualReloadNonce by remember { mutableLongStateOf(0L) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var lastLoadedUrl by remember { mutableStateOf<String?>(null) }
    var lastLoadedReloadNonce by remember { mutableLongStateOf(-1L) }
    var lastManualReloadNonce by remember { mutableLongStateOf(0L) }

    val consoleEntries = remember { mutableStateListOf<PreviewLogEntry>() }

    fun appendConsoleEntry(level: ConsoleLogLevel, tag: String, message: String) {
        if (consoleEntries.size >= MAX_CONSOLE_ENTRIES) {
            consoleEntries.removeAt(0)
        }
        consoleEntries.add(
            PreviewLogEntry(
                level = level,
                tag = tag,
                message = message,
                timestamp = formatNowTime()
            )
        )
    }

    fun triggerStart() {
        val cmd = customCommandInput.trim().takeIf { it.isNotEmpty() }
        val port = customPortInput.trim().toIntOrNull()?.takeIf { it in 1024..65535 }
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onStart(cmd, port)
    }

    // Ensure WebView resources are cleanly released when WebPreviewSheet or WebView stage leaves composition.
    DisposableEffect(webViewRef) {
        val currentWebView = webViewRef
        onDispose {
            currentWebView?.let { wv ->
                runCatching {
                    wv.stopLoading()
                    wv.loadUrl("about:blank")
                    wv.clearHistory()
                    wv.removeAllViews()
                    wv.destroy()
                }
            }
        }
    }

    // Auto-load or reload WebView when server URL changes or file saves bump reloadNonce.
    LaunchedEffect(
        serverState.status,
        serverState.url,
        serverState.reloadNonce,
        manualReloadNonce,
        webViewRef
    ) {
        val wv = webViewRef ?: return@LaunchedEffect
        val url = serverState.url
        if (serverState.status == WebServerStatus.RUNNING && !url.isNullOrBlank()) {
            val parsed = runCatching { Uri.parse(url) }.getOrNull()
            if (isAllowedLocalhostPreviewUri(parsed)) {
                val urlChanged = lastLoadedUrl != url
                val saveReloadRequested = lastLoadedReloadNonce != serverState.reloadNonce
                val manualReloadRequested = lastManualReloadNonce != manualReloadNonce
                if (urlChanged) {
                    wv.loadUrl(url)
                    lastLoadedUrl = url
                    lastLoadedReloadNonce = serverState.reloadNonce
                    lastManualReloadNonce = manualReloadNonce
                } else if (saveReloadRequested || manualReloadRequested) {
                    wv.reload()
                    lastLoadedReloadNonce = serverState.reloadNonce
                    lastManualReloadNonce = manualReloadNonce
                }
            }
        } else {
            lastLoadedUrl = null
            pageLoadProgress = 0
        }
    }

    val consoleSnapshot = consoleEntries.toList()
    val combinedLogs = remember(consoleSnapshot, serverState.logs) {
        val serverEntries = serverState.logs.map { line ->
            PreviewLogEntry(
                level = if (looksLikeErrorLog(line)) ConsoleLogLevel.ERROR else ConsoleLogLevel.SERVER,
                tag = if (looksLikeErrorLog(line)) "SRV ERR" else "SRV",
                message = line,
                timestamp = ""
            )
        }
        serverEntries + consoleSnapshot
    }

    val errorCount = remember(combinedLogs, serverState.status) {
        val count = combinedLogs.count { it.level == ConsoleLogLevel.ERROR }
        if (serverState.status == WebServerStatus.ERROR && count == 0) 1 else count
    }

    val projectLabel = (serverState.projectKind ?: detectedProject?.kind)?.label ?: "Web Project"
    val canControlPage = serverState.status == WebServerStatus.RUNNING && !serverState.url.isNullOrBlank()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(enabled = isConsoleExpanded) {
            isConsoleExpanded = false
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.surface
        ) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.surface,
                contentWindowInsets = WindowInsets(0.dp),
                topBar = {
                    WebPreviewTopBar(
                        workspaceName = serverState.workspaceName?.takeIf { it.isNotBlank() } ?: "Live Preview",
                        projectLabel = projectLabel,
                        serverState = serverState,
                        reducedMotion = reducedMotion,
                        isDarkTheme = isDarkTheme,
                        canControlPage = canControlPage,
                        onDismiss = onDismiss,
                        onReload = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            manualReloadNonce += 1L
                        },
                        onStartOrStop = {
                            if (serverState.status == WebServerStatus.RUNNING ||
                                serverState.status == WebServerStatus.STARTING
                            ) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onStop()
                            } else {
                                triggerStart()
                            }
                        },
                        onOpenInBrowser = {
                            serverState.url?.let { url ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                FileOpener.openUrl(context, url)
                            }
                        }
                    )
                },
                bottomBar = {
                    WebPreviewConsoleDrawer(
                        isExpanded = isConsoleExpanded,
                        errorCount = errorCount,
                        totalCount = combinedLogs.size,
                        logs = combinedLogs,
                        onToggleExpand = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isConsoleExpanded = !isConsoleExpanded
                        },
                        onClear = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            consoleEntries.clear()
                            onClearLogs()
                        }
                    )
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    // Sleek top progress bar driven by WebChromeClient.onProgressChanged
                    AnimatedVisibility(
                        visible = serverState.status == WebServerStatus.RUNNING && pageLoadProgress in 1..99,
                        enter = fadeIn(AgyMotion.effectsFast()),
                        exit = fadeOut(AgyMotion.effectsFast())
                    ) {
                        LinearProgressIndicator(
                            progress = { (pageLoadProgress.coerceIn(0, 100)) / 100f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    }

                    when (serverState.status) {
                        WebServerStatus.IDLE -> {
                            IdlePreviewHero(
                                detectedProject = detectedProject,
                                projectLabel = projectLabel,
                                showAdvancedOptions = showAdvancedOptions,
                                customCommandInput = customCommandInput,
                                customPortInput = customPortInput,
                                onToggleAdvanced = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    showAdvancedOptions = !showAdvancedOptions
                                },
                                onCustomCommandChange = { customCommandInput = it },
                                onCustomPortChange = { customPortInput = it.filter { ch -> ch.isDigit() }.take(5) },
                                onStartClick = { triggerStart() }
                            )
                        }

                        WebServerStatus.STARTING -> {
                            StartingPreviewCard(
                                projectLabel = projectLabel,
                                command = serverState.command.ifBlank { detectedProject?.command ?: "" },
                                onCancel = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onStop()
                                }
                            )
                        }

                        WebServerStatus.ERROR -> {
                            ErrorPreviewCard(
                                projectLabel = projectLabel,
                                errorMessage = serverState.errorMessage,
                                recentLogs = serverState.logs.takeLast(6),
                                onRetry = { triggerStart() },
                                onOpenConsole = { isConsoleExpanded = true }
                            )
                        }

                        WebServerStatus.RUNNING -> {
                            ViewportSwitcherBar(
                                selectedViewport = selectedViewport,
                                onSelectViewport = { viewport ->
                                    if (selectedViewport != viewport) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        selectedViewport = viewport
                                    }
                                }
                            )

                            ResponsiveWebViewStage(
                                selectedViewport = selectedViewport,
                                onWebViewCreated = { wv -> webViewRef = wv },
                                onWebViewDisposed = { wv ->
                                    if (webViewRef === wv) {
                                        webViewRef = null
                                    }
                                },
                                onProgressChanged = { progress -> pageLoadProgress = progress },
                                onConsoleEntry = { level, tag, msg ->
                                    appendConsoleEntry(level, tag, msg)
                                },
                                onOpenExternalUrl = { externalUrl ->
                                    FileOpener.openUrl(context, externalUrl)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WebPreviewTopBar(
    workspaceName: String,
    projectLabel: String,
    serverState: WebDevServerState,
    reducedMotion: Boolean,
    isDarkTheme: Boolean,
    canControlPage: Boolean,
    onDismiss: () -> Unit,
    onReload: () -> Unit,
    onStartOrStop: () -> Unit,
    onOpenInBrowser: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 1.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.statusBars
                        .union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Close Preview"
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = workspaceName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = projectLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        ServerStatusPill(
                            status = serverState.status,
                            port = serverState.port,
                            reducedMotion = reducedMotion,
                            isDarkTheme = isDarkTheme
                        )
                    }
                }

                IconButton(
                    onClick = onReload,
                    enabled = canControlPage
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Reload Preview"
                    )
                }

                IconButton(
                    onClick = onOpenInBrowser,
                    enabled = canControlPage
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "Open in Browser"
                    )
                }

                val isActive = serverState.status == WebServerStatus.RUNNING ||
                    serverState.status == WebServerStatus.STARTING
                val pillContainerColor by animateColorAsState(
                    targetValue = if (isActive) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    animationSpec = AgyMotion.effectsFast(),
                    label = "runStopContainer"
                )
                val pillContentColor by animateColorAsState(
                    targetValue = if (isActive) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onPrimary
                    },
                    animationSpec = AgyMotion.effectsFast(),
                    label = "runStopContent"
                )

                FilledTonalButton(
                    onClick = onStartOrStop,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = pillContainerColor,
                        contentColor = pillContentColor
                    ),
                    modifier = Modifier.heightIn(min = 36.dp)
                ) {
                    Icon(
                        imageVector = if (isActive) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isActive) "Stop" else "Run",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }
    }
}

@Composable
private fun ServerStatusPill(
    status: WebServerStatus,
    port: Int,
    reducedMotion: Boolean,
    isDarkTheme: Boolean
) {
    val liveGreen = if (isDarkTheme) Color(0xFF81C995) else Color(0xFF1E8E3E)
    val liveBg = if (isDarkTheme) Color(0xFF1E3A28) else Color(0xFFE6F4EA)

    val containerColor by animateColorAsState(
        targetValue = when (status) {
            WebServerStatus.RUNNING -> liveBg
            WebServerStatus.STARTING -> MaterialTheme.colorScheme.primaryContainer
            WebServerStatus.ERROR -> MaterialTheme.colorScheme.errorContainer
            WebServerStatus.IDLE -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = AgyMotion.effectsFast(),
        label = "statusPillBg"
    )
    val contentColor by animateColorAsState(
        targetValue = when (status) {
            WebServerStatus.RUNNING -> liveGreen
            WebServerStatus.STARTING -> MaterialTheme.colorScheme.onPrimaryContainer
            WebServerStatus.ERROR -> MaterialTheme.colorScheme.onErrorContainer
            WebServerStatus.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = AgyMotion.effectsFast(),
        label = "statusPillFg"
    )

    Surface(
        shape = CircleShape,
        color = containerColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            when (status) {
                WebServerStatus.RUNNING -> {
                    val pulseAlpha = if (reducedMotion) {
                        1f
                    } else {
                        val transition = rememberInfiniteTransition(label = "liveDotPulse")
                        val anim by transition.animateFloat(
                            initialValue = 1f,
                            targetValue = 0.35f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(durationMillis = 900),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "liveDotAlpha"
                        )
                        anim
                    }
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .graphicsLayer { alpha = pulseAlpha }
                            .clip(CircleShape)
                            .background(liveGreen)
                    )
                    Text(
                        text = if (port > 0) "Live :$port" else "Live",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor
                    )
                }

                WebServerStatus.STARTING -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(10.dp),
                        strokeWidth = 1.6.dp,
                        color = contentColor
                    )
                    Text(
                        text = "Starting",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor
                    )
                }

                WebServerStatus.ERROR -> {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "Error",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor
                    )
                }

                WebServerStatus.IDLE -> {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.outline)
                    )
                    Text(
                        text = "Ready",
                        style = MaterialTheme.typography.labelSmall,
                        color = contentColor
                    )
                }
            }
        }
    }
}

@Composable
private fun ViewportSwitcherBar(
    selectedViewport: PreviewViewport,
    onSelectViewport: (PreviewViewport) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PreviewViewport.entries.forEach { viewport ->
                        val isSelected = viewport == selectedViewport
                        val bgColor by animateColorAsState(
                            targetValue = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                Color.Transparent
                            },
                            animationSpec = AgyMotion.effectsFast(),
                            label = "segmentBg"
                        )
                        val fgColor by animateColorAsState(
                            targetValue = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            animationSpec = AgyMotion.effectsFast(),
                            label = "segmentFg"
                        )
                        val cornerRadius by animateDpAsState(
                            targetValue = if (isSelected) 24.dp else 12.dp,
                            animationSpec = AgyMotion.spatialFast(),
                            label = "segmentCorner"
                        )
                        val icon: ImageVector = when (viewport) {
                            PreviewViewport.MOBILE -> Icons.Default.PhoneAndroid
                            PreviewViewport.TABLET -> Icons.Default.TabletAndroid
                            PreviewViewport.DESKTOP -> Icons.Default.DesktopWindows
                        }

                        Surface(
                            shape = RoundedCornerShape(cornerRadius),
                            color = bgColor,
                            modifier = Modifier
                                .clip(RoundedCornerShape(cornerRadius))
                                .semantics { selected = isSelected }
                                .clickable(role = Role.Tab) { onSelectViewport(viewport) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = fgColor,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = viewport.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = fgColor
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun ResponsiveWebViewStage(
    selectedViewport: PreviewViewport,
    onWebViewCreated: (WebView) -> Unit,
    onWebViewDisposed: (WebView) -> Unit,
    onProgressChanged: (Int) -> Unit,
    onConsoleEntry: (ConsoleLogLevel, String, String) -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var localWebView by remember { mutableStateOf<WebView?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            localWebView?.let { onWebViewDisposed(it) }
            localWebView = null
        }
    }
    BoxWithConstraints(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceContainerLowest),
        contentAlignment = Alignment.TopCenter
    ) {
        val isDesktop = selectedViewport == PreviewViewport.DESKTOP
        val bezelPadding by animateDpAsState(
            targetValue = if (isDesktop) 0.dp else 12.dp,
            animationSpec = AgyMotion.spatialDefault(),
            label = "bezelPadding"
        )
        val bezelCorner by animateDpAsState(
            targetValue = if (isDesktop) 0.dp else 24.dp,
            animationSpec = AgyMotion.spatialDefault(),
            label = "bezelCorner"
        )

        val maxContentWidth = (maxWidth - bezelPadding * 2).coerceAtLeast(240.dp)
        val desiredWidth = selectedViewport.widthDp?.dp?.coerceAtMost(maxContentWidth) ?: maxWidth
        val animatedWidth by animateDpAsState(
            targetValue = desiredWidth,
            animationSpec = AgyMotion.spatialDefault(),
            label = "previewWidth"
        )

        val showDeviceFrame = !isDesktop && maxWidth > 260.dp

        Box(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = bezelPadding, vertical = if (showDeviceFrame) 8.dp else 0.dp)
                .width(animatedWidth)
                .clip(RoundedCornerShape(bezelCorner))
                .then(
                    if (showDeviceFrame) {
                        Modifier
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant,
                                shape = RoundedCornerShape(bezelCorner)
                            )
                            .padding(top = 10.dp, start = 6.dp, end = 6.dp, bottom = 6.dp)
                    } else {
                        Modifier
                    }
                )
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (showDeviceFrame) {
                    // Subtle device bezel top pill + viewport width indicator
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp, start = 8.dp, end = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(42.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.outlineVariant)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${selectedViewport.widthDp}dp",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    shape = RoundedCornerShape(if (showDeviceFrame) 18.dp else 0.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                @Suppress("DEPRECATION")
                                settings.allowFileAccessFromFileURLs = false
                                @Suppress("DEPRECATION")
                                settings.allowUniversalAccessFromFileURLs = false
                                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                settings.useWideViewPort = true
                                settings.loadWithOverviewMode = true
                                settings.setSupportZoom(true)
                                settings.builtInZoomControls = true
                                settings.displayZoomControls = false

                                webViewClient = object : WebViewClient() {
                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        super.onPageStarted(view, url, favicon)
                                        onProgressChanged(10)
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        super.onPageFinished(view, url)
                                        onProgressChanged(100)
                                    }

                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val uri = request?.url ?: return true
                                        if (isAllowedLocalhostPreviewUri(uri)) {
                                            return false
                                        }
                                        val scheme = uri.scheme?.lowercase(Locale.ROOT)
                                        if (scheme == "http" || scheme == "https" || scheme == "mailto") {
                                            onOpenExternalUrl(uri.toString())
                                        }
                                        return true
                                    }

                                    override fun shouldInterceptRequest(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): WebResourceResponse? {
                                        val uri = request?.url
                                        val scheme = uri?.scheme?.lowercase(Locale.ROOT)
                                        // Allow loopback HTTP inside WebView; block file://, content://, and non-localhost HTTP
                                        if (isAllowedLocalhostPreviewUri(uri) || scheme == "https" || scheme == "data" || scheme == "blob") {
                                            return super.shouldInterceptRequest(view, request)
                                        }
                                        return WebResourceResponse(
                                            "text/plain",
                                            "utf-8",
                                            ByteArrayInputStream(ByteArray(0))
                                        )
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?
                                    ) {
                                        super.onReceivedError(view, request, error)
                                        if (request?.isForMainFrame == true) {
                                            val desc = error?.description?.toString()?.ifBlank { null }
                                                ?: "Failed to load preview"
                                            onConsoleEntry(ConsoleLogLevel.ERROR, "NET", desc)
                                        }
                                    }
                                }

                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        onProgressChanged(newProgress)
                                    }

                                    override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                        val msg = consoleMessage ?: return true
                                        val mappedLevel = when (msg.messageLevel()) {
                                            ConsoleMessage.MessageLevel.ERROR -> ConsoleLogLevel.ERROR
                                            ConsoleMessage.MessageLevel.WARNING -> ConsoleLogLevel.WARNING
                                            else -> ConsoleLogLevel.LOG
                                        }
                                        val tag = when (mappedLevel) {
                                            ConsoleLogLevel.ERROR -> "JS ERR"
                                            ConsoleLogLevel.WARNING -> "JS WARN"
                                            else -> "JS"
                                        }
                                        val lineInfo = if (msg.lineNumber() > 0) " (L${msg.lineNumber()})" else ""
                                        onConsoleEntry(mappedLevel, tag, "${msg.message()}$lineInfo")
                                        return true
                                    }
                                }

                                localWebView = this
                                onWebViewCreated(this)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun IdlePreviewHero(
    detectedProject: DetectedWebProject?,
    projectLabel: String,
    showAdvancedOptions: Boolean,
    customCommandInput: String,
    customPortInput: String,
    onToggleAdvanced: () -> Unit,
    onCustomCommandChange: (String) -> Unit,
    onCustomPortChange: (String) -> Unit,
    onStartClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Public,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = "Detected: $projectLabel",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }

                    Text(
                        text = "Preview your site live",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )

                    val hint = detectedProject?.entryHint?.takeIf { it.isNotBlank() }
                    Text(
                        text = if (hint != null) {
                            "Ready to serve $hint locally on your device. Edits auto-refresh the preview."
                        } else {
                            "Launch a local development server and inspect mobile, tablet, or desktop layouts."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }

                Button(
                    onClick = onStartClick,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Start Live Server",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { onToggleAdvanced() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Advanced: Command & Port",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Icon(
                            imageVector = if (showAdvancedOptions) {
                                Icons.Default.KeyboardArrowUp
                            } else {
                                Icons.Default.KeyboardArrowDown
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                AnimatedVisibility(
                    visible = showAdvancedOptions,
                    enter = expandVertically(AgyMotion.spatialDefault()) + fadeIn(AgyMotion.effectsFast()),
                    exit = shrinkVertically(AgyMotion.spatialDefault()) + fadeOut(AgyMotion.effectsFast())
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = customCommandInput,
                            onValueChange = onCustomCommandChange,
                            label = { Text("Custom start command (optional)") },
                            placeholder = {
                                Text(
                                    text = detectedProject?.command?.takeIf { it.isNotBlank() }
                                        ?: "e.g. npm run dev",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = customPortInput,
                            onValueChange = onCustomPortChange,
                            label = { Text("Preferred port (optional)") },
                            placeholder = {
                                Text(
                                    text = detectedProject?.defaultPort?.takeIf { it > 0 }?.toString()
                                        ?: "Auto"
                                )
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StartingPreviewCard(
    projectLabel: String,
    command: String,
    onCancel: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(40.dp),
                    strokeWidth = 3.5.dp
                )
                Text(
                    text = "Starting $projectLabel server…",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                if (command.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(
                            text = command,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonospaceFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                TextButton(onClick = onCancel) {
                    Text("Cancel")
                }
            }
        }
    }
}

@Composable
private fun ErrorPreviewCard(
    projectLabel: String,
    errorMessage: String?,
    recentLogs: List<String>,
    onRetry: () -> Unit,
    onOpenConsole: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f))
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                Text(
                    text = "$projectLabel server failed to start",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )

                Text(
                    text = errorMessage?.takeIf { it.isNotBlank() }
                        ?: "The local server exited before becoming ready. Check logs for details.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                if (recentLogs.isNotEmpty()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF12151A)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            recentLogs.forEach { line ->
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = MonospaceFontFamily,
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp
                                    ),
                                    color = if (looksLikeErrorLog(line)) {
                                        Color(0xFFF28B82)
                                    } else {
                                        Color(0xFFD2D7DF)
                                    },
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                ) {
                    FilledTonalButton(
                        onClick = onOpenConsole,
                        shape = CircleShape
                    ) {
                        Icon(
                            imageVector = Icons.Default.Terminal,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Full Logs")
                    }

                    Button(
                        onClick = onRetry,
                        shape = CircleShape
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Retry")
                    }
                }
            }
        }
    }
}

@Composable
private fun WebPreviewConsoleDrawer(
    isExpanded: Boolean,
    errorCount: Int,
    totalCount: Int,
    logs: List<PreviewLogEntry>,
    onToggleExpand: () -> Unit,
    onClear: () -> Unit
) {
    val listState = rememberLazyListState()

    LaunchedEffect(logs.size, isExpanded) {
        if (isExpanded && logs.isNotEmpty()) {
            listState.animateScrollToItem(logs.lastIndex)
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.navigationBars
                        .union(WindowInsets.ime)
                        .union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                        .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                )
        ) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // Mini Console Pill Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (errorCount > 0) {
                            MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                        }
                    ),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { onToggleExpand() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Terminal,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Console",
                            style = MaterialTheme.typography.labelLarge
                        )
                        if (errorCount > 0) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.errorContainer
                            ) {
                                Text(
                                    text = "$errorCount err",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        } else if (totalCount > 0) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = totalCount.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Icon(
                            imageVector = if (isExpanded) {
                                Icons.Default.KeyboardArrowDown
                            } else {
                                Icons.Default.KeyboardArrowUp
                            },
                            contentDescription = if (isExpanded) "Collapse Console" else "Expand Console",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                AnimatedVisibility(
                    visible = isExpanded || totalCount > 0,
                    enter = fadeIn(AgyMotion.effectsFast()),
                    exit = fadeOut(AgyMotion.effectsFast())
                ) {
                    TextButton(
                        onClick = onClear,
                        enabled = totalCount > 0,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Clear", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            // Expandable dark mono log drawer
            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically(AgyMotion.spatialDefault()) + fadeIn(AgyMotion.effectsFast()),
                exit = shrinkVertically(AgyMotion.spatialDefault()) + fadeOut(AgyMotion.effectsFast())
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF12151A)
                ) {
                    if (logs.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(112.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No console or server output yet",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = MonospaceFontFamily
                                ),
                                color = Color(0xFF8C939E)
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 120.dp, max = 230.dp),
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(logs) { entry ->
                                val textColor = when (entry.level) {
                                    ConsoleLogLevel.ERROR -> Color(0xFFF28B82)
                                    ConsoleLogLevel.WARNING -> Color(0xFFFDD663)
                                    ConsoleLogLevel.LOG -> Color(0xFFA8C7FA)
                                    ConsoleLogLevel.SERVER -> Color(0xFFD2D7DF)
                                }
                                val timePrefix = if (entry.timestamp.isNotEmpty()) "${entry.timestamp} " else ""
                                Text(
                                    text = "$timePrefix[${entry.tag}] ${entry.message}",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = MonospaceFontFamily,
                                        fontSize = 11.sp,
                                        lineHeight = 16.sp
                                    ),
                                    color = textColor
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
