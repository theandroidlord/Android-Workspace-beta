package com.androidworkspace.ui.terminal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.TextDecrease
import androidx.compose.material.icons.rounded.TextIncrease
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.androidworkspace.service.AgySessionService
import com.androidworkspace.ui.todo.TerminalErrorExtractor
import com.termux.terminal.TerminalSession
import com.termux.view.TerminalViewClient
import java.io.File

private val TerminalCanvasBg = Color(0xFF0B0E14)
private val TerminalChromeBg = Color(0xFF11161F)
private val TerminalDivider = Color(0xFF1F2735)
private val TerminalFg = Color(0xFFE6EDF3)
private val TerminalMutedFg = Color(0xFF919CB0)
private val TerminalActivePillBg = Color(0xFF233044)
private val TerminalRunningDot = Color(0xFF3FB950)
private val TerminalStoppedDot = Color(0xFFF85149)

/**
 * Simple, full-screen, flicker-free custom terminal frontend.
 *
 * Uses [FlickerFreeTerminalView] with vsync-coalesced redraws and debounced PTY resizing,
 * direct-to-terminal typing (no extra custom input box), and a single slim header with only
 * basic actions so the terminal gets maximum screen space.
 */
@Composable
fun RawTerminalScreen(
    viewModel: TerminalViewModel,
    modifier: Modifier = Modifier,
    onOpenDrawer: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    onSaveErrorToTodo: ((title: String, notes: String) -> Unit)? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    val session by viewModel.sessionFlow.collectAsState()
    val isCurrentSessionRunning by viewModel.currentSessionRunningFlow.collectAsState()
    val isCtrlActive by viewModel.isCtrlActive.collectAsState()
    val ctrlState by viewModel.ctrlState.collectAsState()
    val fontSizeSp by viewModel.fontSizeSp.collectAsState()
    val sessionType by viewModel.sessionTypeFlow.collectAsState()
    val selectedEngine by viewModel.selectedEngine.collectAsState()
    val pendingMultilinePaste by viewModel.pendingMultilinePaste.collectAsState()
    val pendingDirectorySwitch by viewModel.pendingDirectorySwitch.collectAsState()
    val textSizePx = with(density) { fontSizeSp.sp.roundToPx() }

    var terminalViewRef by remember { mutableStateOf<FlickerFreeTerminalView?>(null) }
    var showOptionsMenu by remember { mutableStateOf(false) }
    var showKillConfirmDialog by remember { mutableStateOf(false) }
    var isCopyMode by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val copyTerminalLog: () -> Unit = {
        val transcript = try {
            session?.emulator?.screen?.transcriptText ?: ""
        } catch (_: Exception) {
            ""
        }

        if (transcript.isBlank()) {
            viewModel.emitFeedback("No output to copy")
        } else {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (clipboard != null) {
                val trimmed = transcript.trimEnd()
                try {
                    clipboard.setPrimaryClip(ClipData.newPlainText("Terminal Output", trimmed))
                    viewModel.emitFeedback("Output copied")
                } catch (_: Exception) {
                    val truncated = trimmed.takeLast(80_000)
                    runCatching {
                        clipboard.setPrimaryClip(ClipData.newPlainText("Terminal Output", truncated))
                        viewModel.emitFeedback("Copied last ${truncated.length} chars")
                    }.onFailure {
                        viewModel.emitFeedback("Copy failed")
                    }
                }
            }
        }
    }

    LaunchedEffect(snackbarHostState) {
        viewModel.feedbackEvents.collect { event ->
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = event.message,
                actionLabel = event.actionLabel,
                duration = if (event.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed && event.isRestartAction) {
                viewModel.restartSession()
            }
        }
    }

    // Start session and route updates through vsync-coalesced redraws to eliminate flicker.
    LaunchedEffect(Unit) {
        AgySessionService.startService(context)
        viewModel.getOrCreateSession()
        viewModel.screenUpdates.collect {
            terminalViewRef?.requestCoalescedScreenUpdate()
        }
    }

    LaunchedEffect(session) {
        isCopyMode = false
    }

    val isAlpine = sessionType == TerminalSessionType.ALPINE_SHELL

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .background(TerminalCanvasBg),
        containerColor = TerminalCanvasBg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TerminalChromeBg)
                    .windowInsetsPadding(
                        WindowInsets.statusBars
                            .union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (onBack != null) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = TerminalFg,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else if (onOpenDrawer != null) {
                        IconButton(
                            onClick = onOpenDrawer,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Menu,
                                contentDescription = "Open menu",
                                tint = TerminalFg,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    // Compact inline session switcher pill — saves ~60dp over a separate row
                    Surface(
                        shape = CircleShape,
                        color = TerminalCanvasBg,
                        border = BorderStroke(1.dp, TerminalDivider),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(2.dp)
                        ) {
                            CompactSessionChip(
                                label = "Shell",
                                selected = isAlpine,
                                onClick = { viewModel.switchSession(TerminalSessionType.ALPINE_SHELL) }
                            )
                            CompactSessionChip(
                                label = selectedEngine.displayName,
                                selected = !isAlpine,
                                onClick = { viewModel.switchSession(TerminalSessionType.AGY_CLI) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    // Calm static status indicator (never recomposes per frame)
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (isCurrentSessionRunning) TerminalRunningDot else TerminalStoppedDot)
                    )

                    Box {
                        IconButton(
                            onClick = { showOptionsMenu = true },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "Terminal options",
                                tint = TerminalMutedFg,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = showOptionsMenu,
                            onDismissRequest = { showOptionsMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Copy output") },
                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    showOptionsMenu = false
                                    copyTerminalLog()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Paste") },
                                leadingIcon = { Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                enabled = session != null && isCurrentSessionRunning,
                                onClick = {
                                    showOptionsMenu = false
                                    if (!viewModel.pasteFromClipboard()) {
                                        viewModel.emitFeedback("Clipboard is empty")
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Clear screen") },
                                leadingIcon = { Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                enabled = session != null && isCurrentSessionRunning,
                                onClick = {
                                    showOptionsMenu = false
                                    viewModel.sendSpecialKey(SpecialKey.CTRL_L)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Larger text (${minOf(28, fontSizeSp + 1)}sp)") },
                                leadingIcon = { Icon(Icons.Rounded.TextIncrease, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                enabled = fontSizeSp < 28,
                                onClick = { viewModel.increaseFontSize() }
                            )
                            DropdownMenuItem(
                                text = { Text("Smaller text (${maxOf(8, fontSizeSp - 1)}sp)") },
                                leadingIcon = { Icon(Icons.Rounded.TextDecrease, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                enabled = fontSizeSp > 8,
                                onClick = { viewModel.decreaseFontSize() }
                            )
                            DropdownMenuItem(
                                text = { Text("Restart") },
                                leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    showOptionsMenu = false
                                    viewModel.restartSession()
                                }
                            )
                            if (onSaveErrorToTodo != null) {
                                DropdownMenuItem(
                                    text = { Text("Save error to To-Do") },
                                    leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                    onClick = {
                                        showOptionsMenu = false
                                        val transcript = try {
                                            session?.emulator?.screen?.transcriptText ?: ""
                                        } catch (_: Exception) {
                                            ""
                                        }
                                        val snippet = TerminalErrorExtractor.extract(transcript)
                                        if (snippet == null) {
                                            viewModel.emitFeedback("No output to save")
                                        } else {
                                            onSaveErrorToTodo(snippet.title, snippet.notes)
                                            viewModel.emitFeedback("Saved to To-Do")
                                        }
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Stop", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                enabled = isCurrentSessionRunning,
                                onClick = {
                                    showOptionsMenu = false
                                    showKillConfirmDialog = true
                                }
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(TerminalDivider)
                )
            }
        },
        bottomBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(TerminalChromeBg)
                    .windowInsetsPadding(
                        WindowInsets.ime
                            .union(WindowInsets.navigationBars)
                            .union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                    )
            ) {
                ExtraKeysToolbar(
                    isCtrlActive = isCtrlActive,
                    onCtrlToggle = { viewModel.toggleCtrl() },
                    onKey = { key -> viewModel.sendSpecialKey(key) },
                    onToggleKeyboard = {
                        terminalViewRef?.let { view ->
                            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                            val isImeVisible = ViewCompat.getRootWindowInsets(view)
                                ?.isVisible(WindowInsetsCompat.Type.ime()) == true
                            if (isImeVisible) {
                                imm?.hideSoftInputFromWindow(view.terminalView.windowToken, 0)
                            } else {
                                if (isCopyMode) {
                                    view.stopTextSelectionMode()
                                    isCopyMode = false
                                }
                                view.focusTerminal()
                                imm?.showSoftInput(view.terminalView, InputMethodManager.SHOW_IMPLICIT)
                            }
                        }
                    },
                    onPaste = {
                        if (!viewModel.pasteFromClipboard()) {
                            viewModel.emitFeedback("Clipboard is empty")
                        }
                    },
                    ctrlState = ctrlState,
                    enabled = session != null && isCurrentSessionRunning
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(TerminalCanvasBg)
        ) {
            if (isCopyMode) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(TerminalActivePillBg)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Select text to copy",
                        color = TerminalFg,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            terminalViewRef?.stopTextSelectionMode()
                            isCopyMode = false
                        }
                    ) {
                        Text("Done", color = TerminalFg, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (session != null && !isCurrentSessionRunning) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(TerminalChromeBg)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Session ended",
                        color = TerminalMutedFg,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = { viewModel.restartSession() },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Restart", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            // Full-bleed flicker-free terminal canvas — no animateContentSize wrapper
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(TerminalCanvasBg)
                    .windowInsetsPadding(
                        WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)
                    )
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        FlickerFreeTerminalView(ctx).apply {
                            setTextSize(textSizePx)
                            tag = textSizePx
                            attachSessionCleanly(session)

                            setTerminalViewClient(object : TerminalViewClient {
                                private var scaleAccumulator = 1.0f

                                override fun onScale(scale: Float): Float {
                                    scaleAccumulator *= scale
                                    return when {
                                        scaleAccumulator >= 1.15f -> {
                                            viewModel.increaseFontSize()
                                            scaleAccumulator = 1.0f
                                            1.0f
                                        }
                                        scaleAccumulator <= 0.85f -> {
                                            viewModel.decreaseFontSize()
                                            scaleAccumulator = 1.0f
                                            1.0f
                                        }
                                        else -> scale
                                    }
                                }

                                override fun onSingleTapUp(e: MotionEvent) {
                                    focusTerminal()
                                    val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                                    imm?.showSoftInput(this@apply.terminalView, InputMethodManager.SHOW_IMPLICIT)
                                }

                                override fun shouldBackButtonBeMappedToEscape(): Boolean = false
                                override fun shouldEnforceCharBasedInput(): Boolean = true
                                override fun shouldUseCtrlSpaceWorkaround(): Boolean = false
                                override fun isTerminalViewSelected(): Boolean = true
                                override fun copyModeChanged(copyMode: Boolean) {
                                    isCopyMode = copyMode
                                }
                                override fun onKeyDown(keyCode: Int, e: KeyEvent?, session: TerminalSession?): Boolean {
                                    if (!KeyEvent.isModifierKey(keyCode)) {
                                        post {
                                            viewModel.unlatchCtrl()
                                            viewModel.unlatchAlt()
                                        }
                                    }
                                    return false
                                }
                                override fun onKeyUp(keyCode: Int, e: KeyEvent?): Boolean = false
                                override fun onLongPress(event: MotionEvent): Boolean = false

                                override fun readControlKey(): Boolean =
                                    viewModel.ctrlState.value != ModifierState.OFF

                                override fun readAltKey(): Boolean =
                                    viewModel.altState.value != ModifierState.OFF
                                override fun readShiftKey(): Boolean = false
                                override fun readFnKey(): Boolean = false
                                override fun onCodePoint(codePoint: Int, ctrlDown: Boolean, session: TerminalSession?): Boolean {
                                    viewModel.unlatchCtrl()
                                    viewModel.unlatchAlt()
                                    return false
                                }
                                override fun onEmulatorSet() {}
                                override fun logError(tag: String, message: String) {}
                                override fun logWarn(tag: String, message: String) {}
                                override fun logInfo(tag: String, message: String) {}
                                override fun logDebug(tag: String, message: String) {}
                                override fun logVerbose(tag: String, message: String) {}
                                override fun logStackTraceWithMessage(tag: String, message: String, e: Exception) {}
                                override fun logStackTrace(tag: String, e: Exception) {}
                            })

                            terminalViewRef = this
                            post {
                                requestFocus()
                                requestCoalescedScreenUpdate()
                            }
                        }
                    },
                    update = { view ->
                        if (view.tag != textSizePx) {
                            view.setTextSize(textSizePx)
                            view.tag = textSizePx
                            view.requestCoalescedScreenUpdate()
                        }
                        if (view.currentSession !== session) {
                            view.attachSessionCleanly(session)
                        }
                    },
                    onRelease = { view ->
                        if (terminalViewRef === view) {
                            terminalViewRef = null
                        }
                    }
                )
            }
        }
    }

    if (pendingMultilinePaste != null) {
        val pastePreview = pendingMultilinePaste.orEmpty().let { text ->
            if (text.length > 200) "${text.take(200)}…" else text
        }
        AlertDialog(
            onDismissRequest = { viewModel.dismissMultilinePaste() },
            title = { Text("Paste multi-line text?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Line breaks may run commands immediately in the shell:")
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = pastePreview,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(8.dp),
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmMultilinePaste(flattenNewlines = false) }) {
                    Text("Paste", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { viewModel.dismissMultilinePaste() }) {
                        Text("Cancel")
                    }
                    TextButton(onClick = { viewModel.confirmMultilinePaste(flattenNewlines = true) }) {
                        Text("Single Line")
                    }
                }
            }
        )
    }

    if (showKillConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showKillConfirmDialog = false },
            title = { Text("Stop session?") },
            text = {
                Text(
                    "Stop the running ${if (isAlpine) "Shell" else selectedEngine.displayName} session?"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showKillConfirmDialog = false
                        viewModel.killSession()
                    }
                ) {
                    Text("Stop", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showKillConfirmDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    pendingDirectorySwitch?.let { targetPath ->
        val folderName = remember(targetPath) {
            File(targetPath).name.ifBlank { targetPath }
        }
        AlertDialog(
            onDismissRequest = { viewModel.dismissPendingDirectorySwitch() },
            title = { Text("Restart in $folderName?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("A session is running. Restart it in this folder?")
                    Text(
                        text = targetPath,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmOpenInDirectory() }) {
                    Text("Restart")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissPendingDirectorySwitch() }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun CompactSessionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 56.dp)
            .height(30.dp)
            .clip(CircleShape)
            .background(if (selected) TerminalActivePillBg else Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) TerminalFg else TerminalMutedFg,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
