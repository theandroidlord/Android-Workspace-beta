package com.androidworkspace.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.WrapText
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.androidworkspace.model.WorkspaceFileItem
import com.androidworkspace.model.WorkspaceFolder
import com.androidworkspace.service.DetectedWebProject
import com.androidworkspace.service.FileOpener
import com.androidworkspace.service.WebDevServerState
import com.androidworkspace.service.WebProjectKind
import com.androidworkspace.service.WebServerStatus
import com.androidworkspace.ui.chat.TwoLineMenuIcon
import com.androidworkspace.ui.theme.AgyMotion
import com.androidworkspace.ui.theme.LocalIsDarkTheme
import com.androidworkspace.ui.theme.LocalReducedMotion
import com.androidworkspace.ui.theme.MonospaceFontFamily
import com.androidworkspace.ui.theme.onSemanticSuccessContainerColor
import com.androidworkspace.ui.theme.semanticSuccessColor
import com.androidworkspace.ui.theme.semanticSuccessContainerColor
import com.androidworkspace.ui.workspaces.VisualCodeEditor
import com.androidworkspace.ui.workspaces.WebPreviewSheet
import java.io.File
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

private const val WIDE_EXPLORER_BREAKPOINT_DP = 840
private const val COMPACT_TOP_BAR_BREAKPOINT_DP = 600

/**
 * Clean Material 3 Expressive mobile Code Editor screen accessed from the navigation drawer.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CodeEditorScreen(
    viewModel: CodeEditorViewModel,
    isDrawerOpen: Boolean,
    onOpenDrawer: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val isDarkTheme = LocalIsDarkTheme.current

    val availableWorkspaces by viewModel.availableWorkspaces.collectAsState()
    val selectedWorkspace by viewModel.selectedWorkspace.collectAsState()
    val explorerSubpath by viewModel.explorerSubpath.collectAsState()
    val explorerEntries by viewModel.explorerEntries.collectAsState()
    val isExplorerLoading by viewModel.isExplorerLoading.collectAsState()
    val openTabs by viewModel.openTabs.collectAsState()
    val activeTabId by viewModel.activeTabId.collectAsState()
    val detectedProjects by viewModel.detectedProjects.collectAsState()
    val webDevServerState by viewModel.webDevServerState.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()

    val activeTab = remember(openTabs, activeTabId) {
        openTabs.firstOrNull { it.id == activeTabId }
    }
    val isActiveTabReadable = activeTab != null &&
        !activeTab.isLoading &&
        !activeTab.isBinary &&
        activeTab.error == null
    val isActiveTabEditable = isActiveTabReadable && !activeTab!!.isTruncated

    var isCompactExplorerOpen by rememberSaveable { mutableStateOf(false) }
    var isWideExplorerOpen by rememberSaveable { mutableStateOf(true) }
    var isFindBarOpen by rememberSaveable { mutableStateOf(false) }
    var findMatchCount by remember { mutableIntStateOf(0) }
    var overflowExpanded by remember { mutableStateOf(false) }

    var showNewFileDialog by rememberSaveable { mutableStateOf(false) }
    var showNewFolderDialog by rememberSaveable { mutableStateOf(false) }

    var pendingCloseTab by remember { mutableStateOf<EditorTab?>(null) }
    var pendingDeleteEntry by remember { mutableStateOf<WorkspaceFileItem?>(null) }

    var showProjectPickerSheet by remember { mutableStateOf(false) }
    var showNoWebProjectDialog by remember { mutableStateOf(false) }
    var previewProject by remember { mutableStateOf<DetectedWebProject?>(null) }
    var showWebPreviewSheet by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusMessage) {
        val message = statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearStatusMessage()
    }

    LaunchedEffect(activeTabId, activeTab?.isBinary, activeTab?.error) {
        if (activeTab == null || activeTab.isBinary || activeTab.error != null) {
            isFindBarOpen = false
        }
        findMatchCount = 0
    }

    val hasActiveOverlayOrFile = overflowExpanded ||
        pendingCloseTab != null ||
        pendingDeleteEntry != null ||
        showNoWebProjectDialog ||
        showNewFileDialog ||
        showNewFolderDialog ||
        showProjectPickerSheet ||
        showWebPreviewSheet ||
        isCompactExplorerOpen ||
        isFindBarOpen ||
        activeTab != null

    BackHandler(enabled = !isDrawerOpen && hasActiveOverlayOrFile) {
        when {
            overflowExpanded -> overflowExpanded = false
            pendingCloseTab != null -> pendingCloseTab = null
            pendingDeleteEntry != null -> pendingDeleteEntry = null
            showNoWebProjectDialog -> showNoWebProjectDialog = false
            showNewFileDialog -> showNewFileDialog = false
            showNewFolderDialog -> showNewFolderDialog = false
            showProjectPickerSheet -> showProjectPickerSheet = false
            showWebPreviewSheet -> showWebPreviewSheet = false
            isCompactExplorerOpen -> isCompactExplorerOpen = false
            isFindBarOpen -> {
                isFindBarOpen = false
                viewModel.setActiveTabFindQuery("")
            }
            activeTab != null -> viewModel.clearActiveTab()
        }
    }

    fun launchWebPreview(project: DetectedWebProject) {
        val alreadyRunningSame = isServerRunningForProject(webDevServerState, project)
        previewProject = project
        showWebPreviewSheet = true
        if (!alreadyRunningSame) {
            val activeIsTargetHtml = activeTab != null &&
                activeTab.isDirty &&
                isHtmlExtension(activeTab.fileItem) &&
                project.entryFile == activeTab.fileItem.name
            if (activeIsTargetHtml) {
                viewModel.saveActiveTab { res ->
                    if (res.isSuccess) {
                        viewModel.startWebPreview(project)
                    }
                }
            } else {
                viewModel.startWebPreview(project)
            }
        }
    }

    fun handleRunClick() {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        if (activeTab != null && isHtmlExtension(activeTab.fileItem)) {
            val target = viewModel.resolveRunTargetForActiveTab()
            if (target != null) {
                launchWebPreview(target)
                return
            }
        }
        when {
            detectedProjects.size == 1 -> launchWebPreview(detectedProjects.first())
            detectedProjects.size > 1 -> showProjectPickerSheet = true
            else -> showNoWebProjectDialog = true
        }
    }

    fun requestCloseTab(tab: EditorTab) {
        if (tab.isDirty) {
            pendingCloseTab = tab
        } else {
            viewModel.closeTab(tab.id)
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWideLayout = maxWidth >= WIDE_EXPLORER_BREAKPOINT_DP.dp
        val isCompactTopBar = maxWidth < COMPACT_TOP_BAR_BREAKPOINT_DP.dp
        val isExplorerHighlighted = if (isWideLayout) isWideExplorerOpen else isCompactExplorerOpen

        val toggleExplorer: () -> Unit = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            if (isWideLayout) {
                isWideExplorerOpen = !isWideExplorerOpen
            } else {
                isCompactExplorerOpen = !isCompactExplorerOpen
            }
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.surface,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = ScaffoldDefaults.contentWindowInsets
                .union(WindowInsets.displayCutout)
                .union(WindowInsets.navigationBars),
            topBar = {
                CodeEditorTopBar(
                    activeTab = activeTab,
                    selectedWorkspace = selectedWorkspace,
                    availableWorkspaces = availableWorkspaces,
                    isCompactWidth = isCompactTopBar,
                    isExplorerOpen = isExplorerHighlighted,
                    isFindBarOpen = isFindBarOpen,
                    isActiveTabEditable = isActiveTabEditable,
                    isActiveTabReadable = isActiveTabReadable,
                    serverState = webDevServerState,
                    reducedMotion = reducedMotion,
                    isDarkTheme = isDarkTheme,
                    overflowExpanded = overflowExpanded,
                    onOpenDrawer = onOpenDrawer,
                    onToggleExplorer = toggleExplorer,
                    onUndo = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.undoActiveTab()
                    },
                    onRedo = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.redoActiveTab()
                    },
                    onSave = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.saveActiveTab()
                    },
                    onRun = { handleRunClick() },
                    onOverflowExpandedChange = { overflowExpanded = it },
                    onNewFile = {
                        overflowExpanded = false
                        showNewFileDialog = true
                    },
                    onNewFolder = {
                        overflowExpanded = false
                        showNewFolderDialog = true
                    },
                    onToggleFind = {
                        overflowExpanded = false
                        val next = !isFindBarOpen
                        isFindBarOpen = next
                        if (!next) {
                            viewModel.setActiveTabFindQuery("")
                        }
                    },
                    onToggleWordWrap = {
                        overflowExpanded = false
                        viewModel.toggleActiveTabWordWrap()
                    },
                    onCloseActiveTab = {
                        overflowExpanded = false
                        activeTab?.let { requestCloseTab(it) }
                    }
                )
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
            ) {
                if (isWideLayout) {
                    AnimatedVisibility(
                        visible = isWideExplorerOpen,
                        enter = if (reducedMotion) EnterTransition.None else {
                            expandHorizontally(AgyMotion.spatialDefaultSpec(reducedMotion)) +
                                fadeIn(AgyMotion.effectsFastSpec(reducedMotion))
                        },
                        exit = if (reducedMotion) ExitTransition.None else {
                            shrinkHorizontally(AgyMotion.spatialDefaultSpec(reducedMotion)) +
                                fadeOut(AgyMotion.effectsFastSpec(reducedMotion))
                        }
                    ) {
                        Row(modifier = Modifier.fillMaxHeight()) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .width(260.dp)
                                    .fillMaxHeight()
                            ) {
                                FileExplorerPanel(
                                    availableWorkspaces = availableWorkspaces,
                                    selectedWorkspace = selectedWorkspace,
                                    explorerSubpath = explorerSubpath,
                                    explorerEntries = explorerEntries,
                                    isExplorerLoading = isExplorerLoading,
                                    activeTabId = activeTabId,
                                    onSelectWorkspace = { viewModel.selectWorkspace(it) },
                                    onNavigateUp = { viewModel.navigateExplorerUp() },
                                    onNavigateSubpath = { viewModel.navigateExplorer(it) },
                                    onOpenFile = { viewModel.openFile(it) },
                                    onRequestNewFile = { showNewFileDialog = true },
                                    onRequestNewFolder = { showNewFolderDialog = true },
                                    onRefresh = { viewModel.refreshWorkspaces() },
                                    onRequestDelete = { pendingDeleteEntry = it },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    AnimatedVisibility(
                        visible = openTabs.isNotEmpty(),
                        enter = if (reducedMotion) EnterTransition.None else {
                            expandVertically(AgyMotion.spatialDefaultSpec(reducedMotion)) +
                                fadeIn(AgyMotion.effectsFastSpec(reducedMotion))
                        },
                        exit = if (reducedMotion) ExitTransition.None else {
                            shrinkVertically(AgyMotion.spatialDefaultSpec(reducedMotion)) +
                                fadeOut(AgyMotion.effectsFastSpec(reducedMotion))
                        }
                    ) {
                        EditorTabStrip(
                            tabs = openTabs,
                            activeTabId = activeTabId,
                            reducedMotion = reducedMotion,
                            onSelectTab = { viewModel.selectTab(it.id) },
                            onCloseTab = { requestCloseTab(it) }
                        )
                    }

                    if (activeTab == null) {
                        EmptyEditorWelcomeState(
                            selectedWorkspace = selectedWorkspace,
                            explorerSubpath = explorerSubpath,
                            explorerEntries = explorerEntries,
                            isExplorerLoading = isExplorerLoading,
                            onBrowseExplorer = {
                                if (isWideLayout) {
                                    isWideExplorerOpen = true
                                } else {
                                    isCompactExplorerOpen = true
                                }
                            },
                            onNewFile = { showNewFileDialog = true },
                            onNavigateUp = { viewModel.navigateExplorerUp() },
                            onNavigateSubpath = { viewModel.navigateExplorer(it) },
                            onOpenFile = { viewModel.openFile(it) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    } else {
                        ActiveTabCanvas(
                            tab = activeTab,
                            isFindBarOpen = isFindBarOpen,
                            findMatchCount = findMatchCount,
                            reducedMotion = reducedMotion,
                            onFindQueryChange = { viewModel.setActiveTabFindQuery(it) },
                            onStepFindMatch = { delta ->
                                viewModel.stepActiveTabFindMatch(delta, findMatchCount)
                            },
                            onCloseFindBar = {
                                isFindBarOpen = false
                                viewModel.setActiveTabFindQuery("")
                            },
                            onValueChange = { viewModel.updateActiveTabValue(it) },
                            onFindMatchesCountChanged = { findMatchCount = it },
                            onOpenExternally = {
                                FileOpener.openFile(
                                    context,
                                    File(activeTab.id),
                                    workspacePath = activeTab.workspacePath
                                )
                            },
                            onShareFile = {
                                FileOpener.shareFile(
                                    context,
                                    File(activeTab.id),
                                    workspacePath = activeTab.workspacePath
                                )
                            },
                            onCloseTab = { requestCloseTab(activeTab) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    }
                }
            }
        }

        if (!isWideLayout && isCompactExplorerOpen) {
            val explorerSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { isCompactExplorerOpen = false },
                sheetState = explorerSheetState,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                dragHandle = { BottomSheetDefaults.DragHandle() }
            ) {
                FileExplorerPanel(
                    availableWorkspaces = availableWorkspaces,
                    selectedWorkspace = selectedWorkspace,
                    explorerSubpath = explorerSubpath,
                    explorerEntries = explorerEntries,
                    isExplorerLoading = isExplorerLoading,
                    activeTabId = activeTabId,
                    onSelectWorkspace = { viewModel.selectWorkspace(it) },
                    onNavigateUp = { viewModel.navigateExplorerUp() },
                    onNavigateSubpath = { viewModel.navigateExplorer(it) },
                    onOpenFile = { entry ->
                        viewModel.openFile(entry)
                        isCompactExplorerOpen = false
                    },
                    onRequestNewFile = { showNewFileDialog = true },
                    onRequestNewFolder = { showNewFolderDialog = true },
                    onRefresh = { viewModel.refreshWorkspaces() },
                    onRequestDelete = { pendingDeleteEntry = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 340.dp, max = 580.dp)
                        .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                )
            }
        }

        if (showProjectPickerSheet) {
            ProjectPickerBottomSheet(
                projects = detectedProjects,
                workspaceName = selectedWorkspace?.name ?: "Workspace",
                onSelectProject = { chosen ->
                    showProjectPickerSheet = false
                    launchWebPreview(chosen)
                },
                onDismiss = { showProjectPickerSheet = false }
            )
        }

        if (showWebPreviewSheet && previewProject != null) {
            WebPreviewSheet(
                serverState = webDevServerState,
                detectedProject = previewProject,
                onStart = { customCmd, port ->
                    previewProject?.let { target ->
                        viewModel.startWebPreview(target, customCommand = customCmd, port = port)
                    }
                },
                onStop = { viewModel.stopWebPreview() },
                onClearLogs = { viewModel.clearWebPreviewLogs() },
                onDismiss = { showWebPreviewSheet = false }
            )
        }

        if (showNewFileDialog) {
            CreateEntryDialog(
                title = "New File",
                label = "File name",
                placeholder = "e.g. index.html, app.js, styles.css",
                initialValue = "",
                confirmLabel = "Create",
                onConfirm = { name ->
                    showNewFileDialog = false
                    viewModel.createFile(
                        fileName = name,
                        initialContent = "",
                        openAfterCreate = true
                    )
                },
                onDismiss = { showNewFileDialog = false }
            )
        }

        if (showNewFolderDialog) {
            CreateEntryDialog(
                title = "New Folder",
                label = "Folder name",
                placeholder = "e.g. src, components, styles",
                initialValue = "",
                confirmLabel = "Create",
                onConfirm = { name ->
                    showNewFolderDialog = false
                    viewModel.createFolder(name)
                },
                onDismiss = { showNewFolderDialog = false }
            )
        }

        pendingCloseTab?.let { dirtyTab ->
            AlertDialog(
                onDismissRequest = { pendingCloseTab = null },
                title = { Text("Save changes?") },
                text = {
                    Text(
                        text = "'${dirtyTab.fileItem.name}' has unsaved edits. Save before closing?",
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = {
                                pendingCloseTab = null
                                viewModel.closeTab(dirtyTab.id)
                            },
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Text("Discard")
                        }
                        Button(
                            onClick = {
                                pendingCloseTab = null
                                viewModel.selectTab(dirtyTab.id)
                                viewModel.saveActiveTab { res ->
                                    if (res.isSuccess) {
                                        viewModel.closeTab(dirtyTab.id)
                                    }
                                }
                            }
                        ) {
                            Text("Save")
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingCloseTab = null }) {
                        Text("Cancel")
                    }
                }
            )
        }

        pendingDeleteEntry?.let { entry ->
            AlertDialog(
                onDismissRequest = { pendingDeleteEntry = null },
                title = { Text("Delete ${if (entry.isDirectory) "folder" else "file"}?") },
                text = {
                    Text(
                        text = if (entry.isDirectory) {
                            "Delete '${entry.name}' and all files inside it? This cannot be undone."
                        } else {
                            "Delete '${entry.name}' from disk? This cannot be undone."
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            pendingDeleteEntry = null
                            viewModel.deleteEntry(entry)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Text("Delete")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { pendingDeleteEntry = null }) {
                        Text("Cancel")
                    }
                }
            )
        }

        if (showNoWebProjectDialog) {
            AlertDialog(
                onDismissRequest = { showNoWebProjectDialog = false },
                icon = {
                    Icon(
                        imageVector = Icons.Default.Public,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                title = { Text("No Web Project Found") },
                text = {
                    Text(
                        text = "No web project in this folder. Open an .html file or a folder with index.html / package.json.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    FilledTonalButton(onClick = { showNoWebProjectDialog = false }) {
                        Text("OK")
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CodeEditorTopBar(
    activeTab: EditorTab?,
    selectedWorkspace: WorkspaceFolder?,
    availableWorkspaces: List<WorkspaceFolder>,
    isCompactWidth: Boolean,
    isExplorerOpen: Boolean,
    isFindBarOpen: Boolean,
    isActiveTabEditable: Boolean,
    isActiveTabReadable: Boolean,
    serverState: WebDevServerState,
    reducedMotion: Boolean,
    isDarkTheme: Boolean,
    overflowExpanded: Boolean,
    onOpenDrawer: (() -> Unit)?,
    onToggleExplorer: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSave: () -> Unit,
    onRun: () -> Unit,
    onOverflowExpandedChange: (Boolean) -> Unit,
    onNewFile: () -> Unit,
    onNewFolder: () -> Unit,
    onToggleFind: () -> Unit,
    onToggleWordWrap: () -> Unit,
    onCloseActiveTab: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val canUndo = remember(activeTab?.id, activeTab?.historyRevision) {
        activeTab?.history?.canUndo == true
    }
    val canRedo = remember(activeTab?.id, activeTab?.historyRevision) {
        activeTab?.history?.canRedo == true
    }

    Surface(color = colorScheme.surface) {
        Column(modifier = Modifier.fillMaxWidth()) {
            TopAppBar(
                windowInsets = TopAppBarDefaults.windowInsets.union(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
                ),
                navigationIcon = {
                    if (onOpenDrawer != null) {
                        TwoLineMenuIcon(onClick = onOpenDrawer)
                    }
                },
                title = {
                    if (activeTab != null) {
                        val breadcrumb = remember(
                            activeTab.id,
                            activeTab.workspacePath,
                            availableWorkspaces,
                            selectedWorkspace
                        ) {
                            buildTabBreadcrumb(activeTab, availableWorkspaces, selectedWorkspace)
                        }
                        FileExplorerTitlePill(
                            fileName = activeTab.fileItem.name,
                            subtitle = when {
                                activeTab.isSaving -> "$breadcrumb • Saving…"
                                activeTab.isLoading -> "$breadcrumb • Loading…"
                                else -> breadcrumb
                            },
                            isDirty = activeTab.isDirty,
                            isExplorerOpen = isExplorerOpen,
                            reducedMotion = reducedMotion,
                            onClick = onToggleExplorer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 6.dp)
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = "Code Editor",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = selectedWorkspace?.name ?: "No workspace selected",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(end = 4.dp)
                    ) {
                        if (!isCompactWidth && isActiveTabEditable && activeTab != null) {
                            UndoRedoButtonGroup(
                                canUndo = canUndo,
                                canRedo = canRedo,
                                onUndo = onUndo,
                                onRedo = onRedo
                            )
                            FindTogglePill(
                                isFindBarOpen = isFindBarOpen,
                                onClick = onToggleFind
                            )
                            SaveStatusPill(
                                isDirty = activeTab.isDirty,
                                isSaving = activeTab.isSaving,
                                justSaved = activeTab.justSaved,
                                reducedMotion = reducedMotion,
                                onClick = onSave
                            )
                        }

                        RunPreviewPill(
                            serverStatus = serverState.status,
                            reducedMotion = reducedMotion,
                            isDarkTheme = isDarkTheme,
                            onClick = onRun
                        )

                        Box {
                            IconButton(
                                onClick = { onOverflowExpandedChange(true) },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = "Editor actions"
                                )
                            }
                            DropdownMenu(
                                expanded = overflowExpanded,
                                onDismissRequest = { onOverflowExpandedChange(false) }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("New File") },
                                    leadingIcon = { Icon(Icons.Default.NoteAdd, contentDescription = null) },
                                    enabled = selectedWorkspace != null,
                                    onClick = onNewFile
                                )
                                DropdownMenuItem(
                                    text = { Text("New Folder") },
                                    leadingIcon = { Icon(Icons.Default.CreateNewFolder, contentDescription = null) },
                                    enabled = selectedWorkspace != null,
                                    onClick = onNewFolder
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Find in File") },
                                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                    enabled = isActiveTabReadable,
                                    onClick = onToggleFind
                                )
                                DropdownMenuItem(
                                    text = { Text("Word Wrap") },
                                    leadingIcon = { Icon(Icons.Default.WrapText, contentDescription = null) },
                                    trailingIcon = if (activeTab?.wordWrap == true) {
                                        { Icon(Icons.Default.Check, contentDescription = null) }
                                    } else null,
                                    enabled = isActiveTabReadable,
                                    onClick = onToggleWordWrap
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Close Tab") },
                                    leadingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
                                    enabled = activeTab != null,
                                    onClick = onCloseActiveTab
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colorScheme.surface
                )
            )

            AnimatedVisibility(
                visible = isCompactWidth && isActiveTabEditable && activeTab != null,
                enter = if (reducedMotion) EnterTransition.None else {
                    expandVertically(AgyMotion.spatialDefaultSpec(reducedMotion)) +
                        fadeIn(AgyMotion.effectsFastSpec(reducedMotion))
                },
                exit = if (reducedMotion) ExitTransition.None else {
                    shrinkVertically(AgyMotion.spatialDefaultSpec(reducedMotion)) +
                        fadeOut(AgyMotion.effectsFastSpec(reducedMotion))
                }
            ) {
                if (activeTab != null) {
                    Surface(
                        color = colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            UndoRedoButtonGroup(
                                canUndo = canUndo,
                                canRedo = canRedo,
                                onUndo = onUndo,
                                onRedo = onRedo
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FindTogglePill(
                                    isFindBarOpen = isFindBarOpen,
                                    onClick = onToggleFind
                                )
                                SaveStatusPill(
                                    isDirty = activeTab.isDirty,
                                    isSaving = activeTab.isSaving,
                                    justSaved = activeTab.justSaved,
                                    reducedMotion = reducedMotion,
                                    onClick = onSave
                                )
                            }
                        }
                    }
                }
            }

            if (activeTab != null) {
                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }
    }
}

@Composable
private fun FileExplorerTitlePill(
    fileName: String,
    subtitle: String,
    isDirty: Boolean,
    isExplorerOpen: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val containerColor by animateColorAsState(
        targetValue = if (isExplorerOpen) {
            colorScheme.primaryContainer
        } else {
            colorScheme.surfaceContainerHigh
        },
        animationSpec = AgyMotion.effectsFast(),
        label = "fileTitlePillBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (isExplorerOpen) {
            colorScheme.onPrimaryContainer
        } else {
            colorScheme.onSurface
        },
        animationSpec = AgyMotion.effectsFast(),
        label = "fileTitlePillFg"
    )
    val iconSeatColor by animateColorAsState(
        targetValue = if (isExplorerOpen) {
            colorScheme.primary.copy(alpha = 0.16f)
        } else {
            colorScheme.surfaceContainerHighest
        },
        animationSpec = AgyMotion.effectsFast(),
        label = "fileTitleMenuSeatBg"
    )
    val cornerRadius by animateDpAsState(
        targetValue = if (isExplorerOpen) 20.dp else 14.dp,
        animationSpec = AgyMotion.spatialFast(),
        label = "fileTitlePillCorner"
    )

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(cornerRadius.coerceAtLeast(8.dp)),
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(
            width = 1.dp,
            color = if (isExplorerOpen) {
                colorScheme.primary.copy(alpha = 0.4f)
            } else {
                colorScheme.outlineVariant.copy(alpha = 0.4f)
            }
        ),
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .semantics {
                role = Role.Button
                contentDescription = "$fileName, ${if (isExplorerOpen) "hide" else "open"} files explorer"
            }
    ) {
        Row(
            modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = iconSeatColor,
                modifier = Modifier.size(30.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Menu,
                        contentDescription = null,
                        tint = if (isExplorerOpen) colorScheme.onPrimaryContainer else colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = fileName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    AnimatedVisibility(
                        visible = isDirty,
                        enter = if (reducedMotion) EnterTransition.None else {
                            fadeIn(AgyMotion.effectsFastSpec(reducedMotion)) +
                                scaleIn(AgyMotion.spatialFastSpec(reducedMotion))
                        },
                        exit = if (reducedMotion) ExitTransition.None else {
                            fadeOut(AgyMotion.effectsFastSpec(reducedMotion)) +
                                scaleOut(AgyMotion.spatialFastSpec(reducedMotion))
                        }
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(start = 6.dp)
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(colorScheme.tertiary)
                        )
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isExplorerOpen) {
                        colorScheme.onPrimaryContainer.copy(alpha = 0.82f)
                    } else {
                        colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun UndoRedoButtonGroup(
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            onClick = onUndo,
            enabled = canUndo,
            shape = RoundedCornerShape(
                topStart = 18.dp,
                bottomStart = 18.dp,
                topEnd = 6.dp,
                bottomEnd = 6.dp
            ),
            color = if (canUndo) {
                colorScheme.surfaceContainerHigh
            } else {
                colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)
            },
            contentColor = if (canUndo) {
                colorScheme.onSurface
            } else {
                colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            },
            modifier = Modifier
                .defaultMinSize(minWidth = 44.dp, minHeight = 36.dp)
                .semantics {
                    role = Role.Button
                    contentDescription = "Undo"
                }
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Undo,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Surface(
            onClick = onRedo,
            enabled = canRedo,
            shape = RoundedCornerShape(
                topStart = 6.dp,
                bottomStart = 6.dp,
                topEnd = 18.dp,
                bottomEnd = 18.dp
            ),
            color = if (canRedo) {
                colorScheme.surfaceContainerHigh
            } else {
                colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)
            },
            contentColor = if (canRedo) {
                colorScheme.onSurface
            } else {
                colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            },
            modifier = Modifier
                .defaultMinSize(minWidth = 44.dp, minHeight = 36.dp)
                .semantics {
                    role = Role.Button
                    contentDescription = "Redo"
                }
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Redo,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun FindTogglePill(
    isFindBarOpen: Boolean,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val containerColor by animateColorAsState(
        targetValue = if (isFindBarOpen) {
            colorScheme.primaryContainer
        } else {
            colorScheme.surfaceContainerHigh
        },
        animationSpec = AgyMotion.effectsFast(),
        label = "findPillBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (isFindBarOpen) {
            colorScheme.onPrimaryContainer
        } else {
            colorScheme.onSurfaceVariant
        },
        animationSpec = AgyMotion.effectsFast(),
        label = "findPillFg"
    )
    val cornerRadius by animateDpAsState(
        targetValue = if (isFindBarOpen) 12.dp else 18.dp,
        animationSpec = AgyMotion.spatialFast(),
        label = "findPillCorner"
    )

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(cornerRadius.coerceAtLeast(6.dp)),
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier
            .defaultMinSize(minWidth = 40.dp, minHeight = 36.dp)
            .semantics {
                role = Role.Button
                contentDescription = if (isFindBarOpen) "Hide find bar" else "Find in file"
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun SaveStatusPill(
    isDirty: Boolean,
    isSaving: Boolean,
    justSaved: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val containerColor by animateColorAsState(
        targetValue = when {
            justSaved -> colorScheme.tertiaryContainer
            isSaving -> colorScheme.secondaryContainer
            isDirty -> colorScheme.primary
            else -> colorScheme.surfaceContainerHigh
        },
        animationSpec = AgyMotion.effectsFast(),
        label = "savePillBg"
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            justSaved -> colorScheme.onTertiaryContainer
            isSaving -> colorScheme.onSecondaryContainer
            isDirty -> colorScheme.onPrimary
            else -> colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
        },
        animationSpec = AgyMotion.effectsFast(),
        label = "savePillFg"
    )

    Surface(
        onClick = onClick,
        enabled = isDirty && !isSaving,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier
            .defaultMinSize(minHeight = 36.dp)
            .semantics {
                role = Role.Button
                contentDescription = when {
                    isSaving -> "Saving file"
                    justSaved -> "Saved"
                    else -> "Save file"
                }
            }
    ) {
        AnimatedContent(
            targetState = when {
                isSaving -> 1
                justSaved -> 2
                else -> 0
            },
            transitionSpec = {
                if (reducedMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    (fadeIn(AgyMotion.effectsFastSpec(reducedMotion)) +
                        scaleIn(AgyMotion.spatialFastSpec(reducedMotion), initialScale = 0.92f))
                        .togetherWith(
                            fadeOut(AgyMotion.effectsFastSpec(reducedMotion)) +
                                scaleOut(AgyMotion.spatialFastSpec(reducedMotion), targetScale = 0.92f)
                        )
                }
            },
            label = "savePillMorph"
        ) { state ->
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                when (state) {
                    1 -> {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = contentColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Saving",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                    2 -> {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Saved",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                    else -> {
                        Icon(
                            imageVector = Icons.Default.Save,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Save",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RunPreviewPill(
    serverStatus: WebServerStatus,
    reducedMotion: Boolean,
    isDarkTheme: Boolean,
    onClick: () -> Unit
) {
    val liveGreen = semanticSuccessColor(isDarkTheme)
    val liveBg = semanticSuccessContainerColor(isDarkTheme)
    val onLiveBg = onSemanticSuccessContainerColor(isDarkTheme)
    val isRunning = serverStatus == WebServerStatus.RUNNING

    val containerColor by animateColorAsState(
        targetValue = if (isRunning) liveBg else MaterialTheme.colorScheme.secondaryContainer,
        animationSpec = AgyMotion.effectsFast(),
        label = "runPillBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (isRunning) onLiveBg else MaterialTheme.colorScheme.onSecondaryContainer,
        animationSpec = AgyMotion.effectsFast(),
        label = "runPillFg"
    )

    val pulseAlpha = if (isRunning && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "runDotPulse")
        val alpha by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900),
                repeatMode = RepeatMode.Reverse
            ),
            label = "runDotAlpha"
        )
        alpha
    } else {
        1f
    }

    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier
            .defaultMinSize(minHeight = 36.dp)
            .semantics {
                role = Role.Button
                contentDescription = if (isRunning) "Live web preview running" else "Run web preview"
            }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (isRunning) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .graphicsLayer { alpha = pulseAlpha }
                        .clip(CircleShape)
                        .background(liveGreen)
                )
            }
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = if (isRunning) "Live" else "Run",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun EditorTabStrip(
    tabs: List<EditorTab>,
    activeTabId: String?,
    reducedMotion: Boolean,
    onSelectTab: (EditorTab) -> Unit,
    onCloseTab: (EditorTab) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(tabs, key = { it.id }) { tab ->
                    val isSelected = tab.id == activeTabId
                    val cornerRadius by animateDpAsState(
                        targetValue = if (isSelected) 16.dp else 10.dp,
                        animationSpec = AgyMotion.spatialFast(),
                        label = "tabCorner"
                    )
                    val containerColor by animateColorAsState(
                        targetValue = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        animationSpec = AgyMotion.effectsFast(),
                        label = "tabBg"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        animationSpec = AgyMotion.effectsFast(),
                        label = "tabFg"
                    )
                    val shape = RoundedCornerShape(cornerRadius.coerceAtLeast(0.dp))
                    val ext = tab.fileItem.extension.ifBlank {
                        tab.fileItem.name.substringAfterLast('.', "")
                    }
                    val (fileIcon, fileTint) = semanticFileIconAndTint(ext)

                    Surface(
                        onClick = { onSelectTab(tab) },
                        shape = shape,
                        color = containerColor,
                        contentColor = contentColor,
                        border = if (isSelected) {
                            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                        } else {
                            null
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = fileIcon,
                                contentDescription = null,
                                tint = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else fileTint,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = tab.fileItem.name,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            AnimatedVisibility(
                                visible = tab.isDirty,
                                enter = if (reducedMotion) EnterTransition.None else {
                                    fadeIn(AgyMotion.effectsFastSpec(false)) + scaleIn(AgyMotion.spatialFastSpec(false))
                                },
                                exit = if (reducedMotion) ExitTransition.None else {
                                    fadeOut(AgyMotion.effectsFastSpec(false)) + scaleOut(AgyMotion.spatialFastSpec(false))
                                }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.tertiary)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = "Close ${tab.fileItem.name}",
                                        onClick = { onCloseTab(tab) }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close ${tab.fileItem.name}",
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ActiveTabCanvas(
    tab: EditorTab,
    isFindBarOpen: Boolean,
    findMatchCount: Int,
    reducedMotion: Boolean,
    onFindQueryChange: (String) -> Unit,
    onStepFindMatch: (Int) -> Unit,
    onCloseFindBar: () -> Unit,
    onValueChange: (androidx.compose.ui.text.input.TextFieldValue) -> Unit,
    onFindMatchesCountChanged: (Int) -> Unit,
    onOpenExternally: () -> Unit,
    onShareFile: () -> Unit,
    onCloseTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        if (tab.isLoading || tab.isSaving) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary
            )
        }

        if (tab.isTruncated && tab.error == null && !tab.isBinary) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Text(
                    text = "File truncated (${formatBytes(tab.fileItem.sizeBytes)}) — read-only preview.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = isFindBarOpen && !tab.isLoading && !tab.isBinary && tab.error == null,
            enter = if (reducedMotion) EnterTransition.None else {
                expandVertically(AgyMotion.spatialDefaultSpec(false)) + fadeIn(AgyMotion.effectsFastSpec(false))
            },
            exit = if (reducedMotion) ExitTransition.None else {
                shrinkVertically(AgyMotion.spatialDefaultSpec(false)) + fadeOut(AgyMotion.effectsFastSpec(false))
            }
        ) {
            FindInFilePillBar(
                query = tab.findQuery,
                activeMatchIndex = tab.activeFindMatchIndex,
                totalMatches = findMatchCount,
                onQueryChange = onFindQueryChange,
                onPrevious = { onStepFindMatch(-1) },
                onNext = { onStepFindMatch(1) },
                onClose = onCloseFindBar
            )
        }

        when {
            tab.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (reducedMotion) {
                            CircularProgressIndicator(
                                progress = { 0.7f },
                                modifier = Modifier.size(32.dp)
                            )
                        } else {
                            CircularProgressIndicator(modifier = Modifier.size(32.dp))
                        }
                        Text(
                            text = "Opening ${tab.fileItem.name}…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            tab.error != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Unable to Open File",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = tab.error,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            FilledTonalButton(onClick = onCloseTab) {
                                Text("Close Tab")
                            }
                        }
                    }
                }
            }

            tab.isBinary -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = "Binary File",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${tab.fileItem.name} (${formatBytes(tab.fileItem.sizeBytes)}) cannot be edited as plain text.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(onClick = onOpenExternally) {
                                    Text("Open Externally")
                                }
                                OutlinedButton(onClick = onShareFile) {
                                    Text("Share")
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                val extension = tab.fileItem.extension.ifBlank {
                    tab.fileItem.name.substringAfterLast('.', "")
                }
                key(tab.id) {
                    VisualCodeEditor(
                        value = tab.value,
                        onValueChange = onValueChange,
                        extension = extension,
                        wordWrap = tab.wordWrap,
                        enabled = !tab.isTruncated && !tab.isSaving,
                        findQuery = if (isFindBarOpen) tab.findQuery else "",
                        activeFindMatchIndex = tab.activeFindMatchIndex,
                        onFindMatchesCountChanged = onFindMatchesCountChanged,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun FindInFilePillBar(
    query: String,
    activeMatchIndex: Int,
    totalMatches: Int,
    onQueryChange: (String) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        decorationBox = { innerTextField ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (query.isEmpty()) {
                                    Text(
                                        text = "Find in file…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                    )
                                }
                                innerTextField()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    )
                    if (query.isNotEmpty()) {
                        val displayIndex = if (totalMatches == 0) 0 else (activeMatchIndex + 1).coerceIn(1, totalMatches)
                        Text(
                            text = "$displayIndex/$totalMatches",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonospaceFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                    IconButton(
                        onClick = onPrevious,
                        enabled = totalMatches > 0,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = "Previous match",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onNext,
                        enabled = totalMatches > 0,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = "Next match",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close find bar",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyEditorWelcomeState(
    selectedWorkspace: WorkspaceFolder?,
    explorerSubpath: String,
    explorerEntries: List<WorkspaceFileItem>,
    isExplorerLoading: Boolean,
    onBrowseExplorer: () -> Unit,
    onNewFile: () -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateSubpath: (String) -> Unit,
    onOpenFile: (WorkspaceFileItem) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    onClick = onBrowseExplorer,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = selectedWorkspace?.name ?: "No workspace",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Code Editor",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Open a file from your workspace or create a new file to begin editing.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onBrowseExplorer,
                        shape = CircleShape
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Browse Explorer")
                    }
                    FilledTonalButton(
                        onClick = onNewFile,
                        enabled = selectedWorkspace != null,
                        shape = CircleShape
                    ) {
                        Icon(
                            imageVector = Icons.Default.NoteAdd,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("New File")
                    }
                }
            }
        }

        if (selectedWorkspace != null) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (explorerSubpath.isNotEmpty()) {
                            IconButton(
                                onClick = onNavigateUp,
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Parent folder",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Text(
                            text = if (explorerSubpath.isEmpty()) {
                                "${selectedWorkspace.name} /"
                            } else {
                                "${selectedWorkspace.name}/$explorerSubpath"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontFamily = MonospaceFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                    when {
                        isExplorerLoading && explorerEntries.isEmpty() -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            }
                        }

                        explorerEntries.isEmpty() -> {
                            Text(
                                text = "This folder is empty. Tap New File above to create one.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }

                        else -> {
                            explorerEntries.take(20).forEach { entry ->
                                val (entryIcon, entryTint) = if (entry.isDirectory) {
                                    Icons.Default.Folder to MaterialTheme.colorScheme.primary
                                } else {
                                    val ext = entry.extension.ifBlank {
                                        entry.name.substringAfterLast('.', "")
                                    }
                                    semanticFileIconAndTint(ext)
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (entry.isDirectory) {
                                                val nextSub = if (explorerSubpath.isEmpty()) {
                                                    entry.name
                                                } else {
                                                    "$explorerSubpath/${entry.name}"
                                                }
                                                onNavigateSubpath(nextSub)
                                            } else {
                                                onOpenFile(entry)
                                            }
                                        }
                                        .padding(horizontal = 16.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = entryIcon,
                                        contentDescription = null,
                                        tint = entryTint,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = entry.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (entry.isDirectory) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (entry.isDirectory) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    } else {
                                        Text(
                                            text = formatBytes(entry.sizeBytes),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = MonospaceFontFamily,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FileExplorerPanel(
    availableWorkspaces: List<WorkspaceFolder>,
    selectedWorkspace: WorkspaceFolder?,
    explorerSubpath: String,
    explorerEntries: List<WorkspaceFileItem>,
    isExplorerLoading: Boolean,
    activeTabId: String?,
    onSelectWorkspace: (WorkspaceFolder) -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateSubpath: (String) -> Unit,
    onOpenFile: (WorkspaceFileItem) -> Unit,
    onRequestNewFile: () -> Unit,
    onRequestNewFolder: () -> Unit,
    onRefresh: () -> Unit,
    onRequestDelete: (WorkspaceFileItem) -> Unit,
    modifier: Modifier = Modifier
) {
    var workspaceMenuExpanded by remember { mutableStateOf(false) }

    Column(modifier = modifier) {
        // Explorer header: Workspace Switcher + New File / Folder
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(modifier = Modifier.weight(1f)) {
                Surface(
                    onClick = { workspaceMenuExpanded = true },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = selectedWorkspace?.name ?: "Workspace",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = "Switch workspace",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                DropdownMenu(
                    expanded = workspaceMenuExpanded,
                    onDismissRequest = { workspaceMenuExpanded = false }
                ) {
                    availableWorkspaces.forEach { ws ->
                        val isCurrent = selectedWorkspace?.path == ws.path
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(
                                        text = ws.name,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (ws.isExternal) {
                                        Text(
                                            text = "Device Storage",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Folder,
                                    contentDescription = null,
                                    tint = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            trailingIcon = if (isCurrent) {
                                { Icon(Icons.Default.Check, contentDescription = null) }
                            } else null,
                            onClick = {
                                workspaceMenuExpanded = false
                                onSelectWorkspace(ws)
                            }
                        )
                    }
                }
            }

            IconButton(
                onClick = onRequestNewFile,
                enabled = selectedWorkspace != null,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.NoteAdd,
                    contentDescription = "New File",
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = onRequestNewFolder,
                enabled = selectedWorkspace != null,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CreateNewFolder,
                    contentDescription = "New Folder",
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = onRefresh,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh Explorer",
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Subfolder breadcrumb + Up button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconButton(
                onClick = onNavigateUp,
                enabled = explorerSubpath.isNotEmpty(),
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowUpward,
                    contentDescription = "Up one folder",
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = if (explorerSubpath.isEmpty()) "/" else "/$explorerSubpath",
                style = MaterialTheme.typography.labelSmall,
                fontFamily = MonospaceFontFamily,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        when {
            selectedWorkspace == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No workspace available",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            isExplorerLoading && explorerEntries.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                }
            }

            explorerEntries.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Empty folder",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FilledTonalButton(onClick = onRequestNewFile) {
                            Text("Create File")
                        }
                    }
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(vertical = 4.dp)
                ) {
                    items(explorerEntries, key = { it.path }) { entry ->
                        val isActiveFile = !entry.isDirectory && activeTabId != null &&
                            sameFilePath(activeTabId, entry.path)
                        ExplorerEntryRow(
                            item = entry,
                            isActive = isActiveFile,
                            onClick = {
                                if (entry.isDirectory) {
                                    val nextSub = if (explorerSubpath.isEmpty()) {
                                        entry.name
                                    } else {
                                        "$explorerSubpath/${entry.name}"
                                    }
                                    onNavigateSubpath(nextSub)
                                } else {
                                    onOpenFile(entry)
                                }
                            },
                            onDelete = { onRequestDelete(entry) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ExplorerEntryRow(
    item: WorkspaceFileItem,
    isActive: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var menuExpanded by remember { mutableStateOf(false) }

    val (icon, tint) = if (item.isDirectory) {
        Icons.Default.Folder to MaterialTheme.colorScheme.primary
    } else {
        val ext = item.extension.ifBlank { item.name.substringAfterLast('.', "") }
        semanticFileIconAndTint(ext)
    }

    Surface(
        color = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            Color.Transparent
        },
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    menuExpanded = true
                }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = when {
                    isActive -> FontWeight.SemiBold
                    item.isDirectory -> FontWeight.Medium
                    else -> FontWeight.Normal
                },
                color = if (isActive) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (item.isDirectory) {
                if (item.childCount != null) {
                    Text(
                        text = "${item.childCount}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonospaceFontFamily,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            } else {
                Text(
                    text = formatBytes(item.sizeBytes),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = MonospaceFontFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Actions for ${item.name}",
                        modifier = Modifier.size(16.dp)
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(if (item.isDirectory) "Open Folder" else "Open in Editor") },
                        leadingIcon = {
                            Icon(
                                imageVector = if (item.isDirectory) Icons.Default.FolderOpen else Icons.Default.Code,
                                contentDescription = null
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onClick()
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Delete",
                                color = MaterialTheme.colorScheme.error
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProjectPickerBottomSheet(
    projects: List<DetectedWebProject>,
    workspaceName: String,
    onSelectProject: (DetectedWebProject) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BottomSheetDefaults.ContainerColor,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Select Project to Run",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Multiple runnable web projects detected in $workspaceName",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(projects, key = { "${it.projectRootPath}:${it.entryHint}" }) { project ->
                    Surface(
                        onClick = { onSelectProject(project) },
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (project.relativeLabel == ".") {
                                            "Root (.)"
                                        } else {
                                            project.relativeLabel
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.secondaryContainer
                                    ) {
                                        Text(
                                            text = project.kind.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = project.entryHint,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = MonospaceFontFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Run ${project.relativeLabel}",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateEntryDialog(
    title: String,
    label: String,
    placeholder: String,
    initialValue: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var input by rememberSaveable(initialValue) { mutableStateOf(initialValue) }
    val trimmed = input.trim()
    val error = when {
        trimmed.isEmpty() -> null
        trimmed == "." || trimmed == ".." -> "Invalid name"
        trimmed.contains('/') || trimmed.contains('\\') || trimmed.contains('\u0000') ->
            "Name cannot contain path separators"
        else -> null
    }
    val canSubmit = trimmed.isNotEmpty() && error == null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    label = { Text(label) },
                    placeholder = { Text(placeholder) },
                    singleLine = true,
                    isError = error != null,
                    supportingText = error?.let { msg -> { Text(msg) } },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(trimmed) },
                enabled = canSubmit
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun semanticFileIconAndTint(extension: String): Pair<ImageVector, Color> {
    return when (extension.lowercase(Locale.ROOT)) {
        "kt", "kts", "java", "py", "c", "cpp", "cc", "cxx", "h", "hpp",
        "cs", "rs", "go", "swift", "dart", "rb", "php", "scala", "lua",
        "r", "sql", "gradle", "groovy", "proto" ->
            Icons.Default.Code to MaterialTheme.colorScheme.primary
        "js", "jsx", "ts", "tsx", "mjs", "html", "htm", "css", "scss", "sass", "less" ->
            Icons.Default.Code to MaterialTheme.colorScheme.tertiary
        "json", "json5", "xml", "yaml", "yml", "toml", "ini", "conf", "cfg", "properties" ->
            Icons.Default.DataObject to MaterialTheme.colorScheme.secondary
        "png", "jpg", "jpeg", "webp", "gif", "bmp", "ico", "svg" ->
            Icons.Default.Image to MaterialTheme.colorScheme.tertiary
        "sh", "bash", "zsh", "fish", "ps1", "bat", "cmd" ->
            Icons.Default.Terminal to MaterialTheme.colorScheme.secondary
        else ->
            Icons.Default.Description to MaterialTheme.colorScheme.onSurfaceVariant
    }
}

private fun isHtmlExtension(item: WorkspaceFileItem): Boolean {
    val ext = item.extension.ifBlank { item.name.substringAfterLast('.', "") }
        .lowercase(Locale.ROOT)
    return ext == "html" || ext == "htm"
}

private fun buildTabBreadcrumb(
    tab: EditorTab,
    availableWorkspaces: List<WorkspaceFolder>,
    selectedWorkspace: WorkspaceFolder?
): String {
    val wsName = availableWorkspaces.firstOrNull { sameFilePath(it.path, tab.workspacePath) }?.name
        ?: selectedWorkspace?.takeIf { sameFilePath(it.path, tab.workspacePath) }?.name
        ?: File(tab.workspacePath).name.ifBlank { "Workspace" }

    val parentPath = File(tab.id).parent ?: tab.workspacePath
    val relParent = try {
        val base = File(tab.workspacePath).toPath().toAbsolutePath().normalize()
        val parent = File(parentPath).toPath().toAbsolutePath().normalize()
        if (parent == base) {
            ""
        } else if (parent.startsWith(base)) {
            base.relativize(parent).toString().replace('\\', '/')
        } else {
            ""
        }
    } catch (_: Exception) {
        ""
    }
    return if (relParent.isEmpty()) wsName else "$wsName/$relParent"
}

private fun isServerRunningForProject(
    serverState: WebDevServerState,
    project: DetectedWebProject
): Boolean {
    if (serverState.status != WebServerStatus.RUNNING) return false
    val runningWs = serverState.workspacePath ?: return false
    val targetRoot = project.projectRootPath.ifBlank { return false }
    if (!sameFilePath(runningWs, targetRoot)) return false
    val entry = project.entryFile
    if (entry != null && project.kind == WebProjectKind.STATIC) {
        return serverState.url?.endsWith("/$entry") == true
    }
    return true
}

private fun sameFilePath(a: String, b: String): Boolean {
    if (a == b) return true
    return try {
        File(a).toPath().toAbsolutePath().normalize() == File(b).toPath().toAbsolutePath().normalize()
    } catch (_: Exception) {
        a.replace('\\', '/').trimEnd('/') == b.replace('\\', '/').trimEnd('/')
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB")
    val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, 3)
    return String.format(Locale.US, "%.1f %s", bytes / 1024.0.pow(digitGroups.toDouble()), units[digitGroups])
}
