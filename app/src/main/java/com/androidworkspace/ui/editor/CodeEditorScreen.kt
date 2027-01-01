package com.androidworkspace.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.androidworkspace.model.WorkspaceFileItem
import com.androidworkspace.model.WorkspaceFolder
import com.androidworkspace.service.DetectedWebProject
import com.androidworkspace.service.FileOpener
import com.androidworkspace.service.WebProjectKind
import com.androidworkspace.service.WebServerStatus
import com.androidworkspace.ui.chat.ChatLoggerSheet
import com.androidworkspace.ui.components.LoadingMorphIndicator
import com.androidworkspace.ui.components.rememberCodeHighlightColors
import com.androidworkspace.ui.components.resolveHighlightLanguageConfig
import com.androidworkspace.ui.theme.AgyMotion
import com.androidworkspace.ui.theme.LocalIsDarkTheme
import com.androidworkspace.ui.theme.LocalReducedMotion
import com.androidworkspace.ui.theme.MonospaceFontFamily
import com.androidworkspace.ui.workspaces.VisualCodeEditor
import com.androidworkspace.ui.workspaces.WebPreviewSheet
import com.androidworkspace.ui.workspaces.createCodeHighlightLineCache
import java.io.File
import java.util.Locale
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

private const val WIDE_EXPLORER_BREAKPOINT_DP = 840
private const val WELCOME_ENTRIES_LIMIT = 30
private const val MAX_WARM_EDITOR_TABS = 4

private data class TabScrollStates(
    val vertical: ScrollState = ScrollState(0),
    val horizontal: ScrollState = ScrollState(0),
    val lazyList: LazyListState = LazyListState()
)

// Pre-allocated shapes so animated composables never allocate RoundedCornerShape per frame.
private val TAB_SELECTED_SHAPE = RoundedCornerShape(16.dp)
private val TAB_UNSELECTED_SHAPE = RoundedCornerShape(10.dp)
private val FIND_CARD_SHAPE = RoundedCornerShape(20.dp)
private val FIND_INPUT_SHAPE = RoundedCornerShape(16.dp)
private val BANNER_SHAPE = RoundedCornerShape(16.dp)
private val HERO_CARD_SHAPE = RoundedCornerShape(28.dp)
private val DIALOG_SHAPE = RoundedCornerShape(28.dp)
private val DIRECTORY_CARD_SHAPE = RoundedCornerShape(24.dp)
private val STATUS_CARD_SHAPE = RoundedCornerShape(24.dp)
private val PROJECT_ITEM_SHAPE = RoundedCornerShape(18.dp)
private val WELCOME_ROW_SHAPE = RoundedCornerShape(14.dp)
private val WELCOME_ICON_SEAT_SHAPE = RoundedCornerShape(10.dp)
private val TYPE_BADGE_SHAPE = RoundedCornerShape(8.dp)

private sealed interface CloseMultipleTabsRequest {
    data class CloseOthers(val keepTab: EditorTab) : CloseMultipleTabsRequest
    data object CloseAll : CloseMultipleTabsRequest
}

/**
 * Clean Material 3 Expressive mobile Code Editor IDE screen accessed from the navigation drawer.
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
    val coroutineScope = rememberCoroutineScope()

    val availableWorkspaces by viewModel.availableWorkspaces.collectAsState()
    val selectedWorkspace by viewModel.selectedWorkspace.collectAsState()
    val explorerSubpath by viewModel.explorerSubpath.collectAsState()
    val explorerEntries by viewModel.explorerEntries.collectAsState()
    val isExplorerLoading by viewModel.isExplorerLoading.collectAsState()
    val showHiddenFiles by viewModel.showHiddenFiles.collectAsState()
    val openTabs by viewModel.openTabs.collectAsState()
    val activeTabId by viewModel.activeTabId.collectAsState()
    val editorFontSizeSp by viewModel.editorFontSizeSp.collectAsState()
    val editorAutoIndent by viewModel.editorAutoIndent.collectAsState()
    val editorAutoPair by viewModel.editorAutoPair.collectAsState()
    val outlineSymbols by viewModel.outlineSymbols.collectAsState()
    val isOutlineLoading by viewModel.isOutlineLoading.collectAsState()
    val externalChangeTabId by viewModel.externalChangeTabId.collectAsState()
    val detectedProjects by viewModel.detectedProjects.collectAsState()
    // Collect lightweight summary only — full webDevServerState is collected solely inside WebPreviewSheet.
    val webPreviewSummary by viewModel.webPreviewSummary.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()

    val activeTab = remember(openTabs, activeTabId) {
        openTabs.firstOrNull { it.id == activeTabId }
    }
    val isActiveTabReadable = activeTab != null &&
        !activeTab.isLoading &&
        !activeTab.isBinary &&
        activeTab.error == null
    val isActiveTabEditable = isActiveTabReadable && !activeTab!!.isTruncated
    val isActiveTabMarkdown = activeTab != null && isMarkdownExtension(activeTab.fileItem)

    // Per-tab scroll state cache and LRU warm composition pool (cleaned up when tabs close).
    val tabScrollStates = remember { mutableMapOf<String, TabScrollStates>() }
    val warmTabIds = remember { mutableStateListOf<String>() }
    val openTabIds = remember(openTabs) { openTabs.mapTo(HashSet(openTabs.size)) { it.id } }
    val openTabsById = remember(openTabs) { openTabs.associateBy { it.id } }
    var findMatchCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(openTabIds, activeTabId) {
        tabScrollStates.keys.retainAll(openTabIds)
        warmTabIds.removeAll { it !in openTabIds }
        val currentId = activeTabId
        if (currentId != null && currentId in openTabIds) {
            warmTabIds.remove(currentId)
            warmTabIds.add(currentId)
            while (warmTabIds.size > MAX_WARM_EDITOR_TABS) {
                warmTabIds.removeAt(0)
            }
        }
        if (activeTab?.findQuery.isNullOrEmpty()) {
            findMatchCount = 0
        }
    }

    // Screen-level syntax highlight line cache keyed by language, automatically reset on palette change.
    val highlightColors = rememberCodeHighlightColors()
    val lineHighlightCacheByLang = remember(highlightColors) {
        mutableMapOf<String, MutableMap<String, AnnotatedString>>()
    }

    var isCompactExplorerOpen by rememberSaveable { mutableStateOf(false) }
    var isWideExplorerOpen by rememberSaveable { mutableStateOf(true) }
    var isFindBarOpen by rememberSaveable { mutableStateOf(false) }
    var isReplaceExpanded by rememberSaveable { mutableStateOf(false) }
    var replaceQuery by rememberSaveable { mutableStateOf("") }
    var overflowExpanded by remember { mutableStateOf(false) }

    var showNewFileDialog by rememberSaveable { mutableStateOf(false) }
    var showNewFolderDialog by rememberSaveable { mutableStateOf(false) }
    var showGoToLineDialog by rememberSaveable { mutableStateOf(false) }
    var pendingRenameEntry by remember { mutableStateOf<WorkspaceFileItem?>(null) }

    var pendingCloseTab by remember { mutableStateOf<EditorTab?>(null) }
    var pendingCloseMultiple by remember { mutableStateOf<CloseMultipleTabsRequest?>(null) }
    var pendingDeleteEntry by remember { mutableStateOf<WorkspaceFileItem?>(null) }

    var showProjectPickerSheet by remember { mutableStateOf(false) }
    var showNoWebProjectDialog by remember { mutableStateOf(false) }
    var previewProject by remember { mutableStateOf<DetectedWebProject?>(null) }
    var showWebPreviewSheet by remember { mutableStateOf(false) }
    var showOutlineSheet by rememberSaveable { mutableStateOf(false) }
    var showMarkdownPreviewSheet by rememberSaveable { mutableStateOf(false) }
    var showPerfLogsSheet by rememberSaveable { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }

    DisposableEffect(viewModel) {
        val enterNs = System.nanoTime()
        viewModel.perfLogger.logSessionEnter(
            workspaceName = viewModel.selectedWorkspace.value?.name,
            tabsCount = viewModel.openTabs.value.size,
            activeFile = viewModel.openTabs.value.firstOrNull { it.id == viewModel.activeTabId.value }?.fileItem?.name
        )
        viewModel.perfLogger.startFrameMonitor()
        onDispose {
            viewModel.perfLogger.stopFrameMonitor()
            viewModel.perfLogger.logSessionExit((System.nanoTime() - enterNs) / 1_000_000L)
        }
    }

    // Check if the active file was modified externally when switching tabs or resuming the app.
    LaunchedEffect(activeTab?.id) {
        if (activeTab != null) {
            viewModel.checkActiveTabExternalChange()
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentActiveTabId by rememberUpdatedState(activeTabId)
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && currentActiveTabId != null) {
                viewModel.checkActiveTabExternalChange()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(statusMessage) {
        val message = statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.clearStatusMessage()
    }

    LaunchedEffect(activeTabId, activeTab?.isBinary, activeTab?.error) {
        if (activeTab == null || activeTab.isBinary || activeTab.error != null) {
            isFindBarOpen = false
            isReplaceExpanded = false
            showOutlineSheet = false
            showMarkdownPreviewSheet = false
        }
        findMatchCount = 0
    }

    val openOutlineSheet: () -> Unit = {
        viewModel.refreshActiveTabOutline()
        showOutlineSheet = true
    }

    val hasActiveOverlayOrFile = overflowExpanded ||
        pendingCloseTab != null ||
        pendingCloseMultiple != null ||
        pendingDeleteEntry != null ||
        pendingRenameEntry != null ||
        showGoToLineDialog ||
        showNoWebProjectDialog ||
        showNewFileDialog ||
        showNewFolderDialog ||
        showProjectPickerSheet ||
        showWebPreviewSheet ||
        showOutlineSheet ||
        showMarkdownPreviewSheet ||
        showPerfLogsSheet ||
        isCompactExplorerOpen ||
        isFindBarOpen ||
        activeTab != null

    BackHandler(enabled = !isDrawerOpen && hasActiveOverlayOrFile) {
        when {
            overflowExpanded -> overflowExpanded = false
            pendingCloseTab != null -> pendingCloseTab = null
            pendingCloseMultiple != null -> pendingCloseMultiple = null
            pendingDeleteEntry != null -> pendingDeleteEntry = null
            pendingRenameEntry != null -> pendingRenameEntry = null
            showGoToLineDialog -> showGoToLineDialog = false
            showNoWebProjectDialog -> showNoWebProjectDialog = false
            showNewFileDialog -> showNewFileDialog = false
            showNewFolderDialog -> showNewFolderDialog = false
            showProjectPickerSheet -> showProjectPickerSheet = false
            showWebPreviewSheet -> showWebPreviewSheet = false
            showOutlineSheet -> showOutlineSheet = false
            showMarkdownPreviewSheet -> showMarkdownPreviewSheet = false
            showPerfLogsSheet -> showPerfLogsSheet = false
            isCompactExplorerOpen -> isCompactExplorerOpen = false
            isFindBarOpen -> {
                isFindBarOpen = false
                isReplaceExpanded = false
                viewModel.setActiveTabFindQuery("")
            }
            activeTab != null -> viewModel.clearActiveTab()
        }
    }

    fun launchWebPreview(project: DetectedWebProject) {
        val alreadyRunningSame = isServerRunningForProject(webPreviewSummary, project)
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

    fun requestCloseOtherTabs(keepTab: EditorTab) {
        val hasDirtyOthers = openTabs.any { it.id != keepTab.id && it.isDirty }
        if (hasDirtyOthers) {
            pendingCloseMultiple = CloseMultipleTabsRequest.CloseOthers(keepTab)
        } else {
            viewModel.closeOtherTabs(keepTab.id)
        }
    }

    fun requestCloseAllTabs() {
        if (openTabs.any { it.isDirty }) {
            pendingCloseMultiple = CloseMultipleTabsRequest.CloseAll
        } else {
            viewModel.closeAllTabs()
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWideLayout = maxWidth >= WIDE_EXPLORER_BREAKPOINT_DP.dp
        val isExplorerOpen = if (isWideLayout) isWideExplorerOpen else isCompactExplorerOpen

        LaunchedEffect(isWideLayout) {
            if (isWideLayout && isCompactExplorerOpen) {
                isCompactExplorerOpen = false
            }
        }

        val toggleExplorer: () -> Unit = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            if (isWideLayout) {
                isWideExplorerOpen = !isWideExplorerOpen
            } else {
                isCompactExplorerOpen = !isCompactExplorerOpen
            }
        }

        val closeCompactExplorerIfNeeded: () -> Unit = {
            if (!isWideLayout) {
                isCompactExplorerOpen = false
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
                    openTabs = openTabs,
                    selectedWorkspace = selectedWorkspace,
                    availableWorkspaces = availableWorkspaces,
                    hasDetectedProjects = detectedProjects.isNotEmpty(),
                    isExplorerOpen = isExplorerOpen,
                    isActiveTabEditable = isActiveTabEditable,
                    isActiveTabReadable = isActiveTabReadable,
                    isMarkdownFile = isActiveTabMarkdown,
                    autoIndent = editorAutoIndent,
                    autoPair = editorAutoPair,
                    webPreviewStatus = webPreviewSummary.status,
                    fontSizeSp = editorFontSizeSp,
                    reducedMotion = reducedMotion,
                    isDarkTheme = isDarkTheme,
                    overflowExpanded = overflowExpanded,
                    onOpenDrawer = onOpenDrawer,
                    onToggleExplorer = toggleExplorer,
                    onSelectTab = { viewModel.selectTab(it.id) },
                    onSave = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.saveActiveTab()
                    },
                    onRun = { handleRunClick() },
                    onOverflowExpandedChange = { overflowExpanded = it },
                    onOpenFindReplace = { isFindBarOpen = true },
                    onOpenGoToLine = { showGoToLineDialog = true },
                    onOpenOutline = openOutlineSheet,
                    onOpenMarkdownPreview = { showMarkdownPreviewSheet = true },
                    onToggleWordWrap = { viewModel.toggleActiveTabWordWrap() },
                    onToggleAutoIndent = { viewModel.toggleEditorAutoIndent() },
                    onToggleAutoPair = { viewModel.toggleEditorAutoPair() },
                    onAdjustFontSize = { delta -> viewModel.adjustFontSize(delta) },
                    onOpenExternally = {
                        activeTab?.let { tab ->
                            FileOpener.openFile(
                                context,
                                File(tab.id),
                                workspacePath = tab.workspacePath
                            )
                        }
                    },
                    onShareFile = {
                        activeTab?.let { tab ->
                            FileOpener.shareFile(
                                context,
                                File(tab.id),
                                workspacePath = tab.workspacePath
                            )
                        }
                    },
                    onReloadActiveTab = {
                        activeTab?.let { tab -> viewModel.reloadTab(tab.id) }
                    },
                    onNewFile = { showNewFileDialog = true },
                    onNewFolder = { showNewFolderDialog = true },
                    onCloseActiveTab = {
                        activeTab?.let { requestCloseTab(it) }
                    },
                    onCloseOtherTabs = {
                        activeTab?.let { requestCloseOtherTabs(it) }
                    },
                    onCloseAllTabs = { requestCloseAllTabs() },
                    onOpenPerfLogs = { showPerfLogsSheet = true }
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
                                    .width(280.dp)
                                    .fillMaxHeight()
                            ) {
                                CodeEditorSidebar(
                                    availableWorkspaces = availableWorkspaces,
                                    selectedWorkspace = selectedWorkspace,
                                    explorerSubpath = explorerSubpath,
                                    explorerEntries = explorerEntries,
                                    isExplorerLoading = isExplorerLoading,
                                    showHiddenFiles = showHiddenFiles,
                                    openTabs = openTabs,
                                    activeTabId = activeTabId,
                                    activeTab = activeTab,
                                    isActiveTabReadable = isActiveTabReadable,
                                    isMarkdownFile = isActiveTabMarkdown,
                                    autoIndent = editorAutoIndent,
                                    autoPair = editorAutoPair,
                                    fontSizeSp = editorFontSizeSp,
                                    showCloseButton = false,
                                    reducedMotion = reducedMotion,
                                    onCloseSidebar = { isWideExplorerOpen = false },
                                    onOpenAppDrawer = onOpenDrawer,
                                    onSelectWorkspace = { viewModel.selectWorkspace(it) },
                                    onNavigateUp = { viewModel.navigateExplorerUp() },
                                    onNavigateSubpath = { viewModel.navigateExplorer(it) },
                                    onOpenFile = { viewModel.openFile(it) },
                                    onSelectTab = { viewModel.selectTab(it.id) },
                                    onSaveTabById = { viewModel.saveTabById(it) },
                                    onSaveAllDirtyTabs = { viewModel.saveAllDirtyTabs() },
                                    onCloseTab = { requestCloseTab(it) },
                                    onCloseAllTabs = { requestCloseAllTabs() },
                                    onRequestNewFile = { showNewFileDialog = true },
                                    onRequestNewFolder = { showNewFolderDialog = true },
                                    onToggleHiddenFiles = { viewModel.toggleShowHiddenFiles() },
                                    onRefresh = { viewModel.refreshWorkspaces() },
                                    onRequestRename = { pendingRenameEntry = it },
                                    onRequestDelete = { pendingDeleteEntry = it },
                                    onCopyPathFeedback = { msg ->
                                        coroutineScope.launch { snackbarHostState.showSnackbar(msg) }
                                    },
                                    onOpenFindReplace = { isFindBarOpen = true },
                                    onOpenGoToLine = { showGoToLineDialog = true },
                                    onOpenOutline = openOutlineSheet,
                                    onOpenMarkdownPreview = { showMarkdownPreviewSheet = true },
                                    onToggleWordWrap = { viewModel.toggleActiveTabWordWrap() },
                                    onToggleAutoIndent = { viewModel.toggleEditorAutoIndent() },
                                    onToggleAutoPair = { viewModel.toggleEditorAutoPair() },
                                    onRun = { handleRunClick() },
                                    onAdjustFontSize = { viewModel.adjustFontSize(it) },
                                    onOpenPerfLogs = { showPerfLogsSheet = true }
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
                            onSaveTab = { viewModel.saveTabById(it.id) },
                            onReloadTab = { viewModel.reloadTab(it.id) },
                            onCloseTab = { requestCloseTab(it) },
                            onCloseOtherTabs = { requestCloseOtherTabs(it) },
                            onCloseSavedTabs = { viewModel.closeSavedTabs() },
                            onCloseAllTabs = { requestCloseAllTabs() }
                        )
                    }

                    if (activeTab == null) {
                        EmptyEditorWelcomeState(
                            availableWorkspaces = availableWorkspaces,
                            selectedWorkspace = selectedWorkspace,
                            hasDetectedProjects = detectedProjects.isNotEmpty(),
                            explorerSubpath = explorerSubpath,
                            explorerEntries = explorerEntries,
                            isExplorerLoading = isExplorerLoading,
                            reducedMotion = reducedMotion,
                            onSelectWorkspace = { viewModel.selectWorkspace(it) },
                            onBrowseExplorer = {
                                if (isWideLayout) {
                                    isWideExplorerOpen = true
                                } else {
                                    isCompactExplorerOpen = true
                                }
                            },
                            onNewFile = { showNewFileDialog = true },
                            onRunPreview = { handleRunClick() },
                            onNavigateUp = { viewModel.navigateExplorerUp() },
                            onNavigateSubpath = { viewModel.navigateExplorer(it) },
                            onOpenFile = { viewModel.openFile(it) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    } else {
                        val pooledTabs = buildList {
                            for (id in warmTabIds) {
                                val tab = openTabsById[id]
                                if (tab != null && tab.id != activeTab.id) {
                                    add(tab)
                                }
                            }
                            add(activeTab)
                        }.takeLast(MAX_WARM_EDITOR_TABS)

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            pooledTabs.forEach { pooledTab ->
                                key(pooledTab.id) {
                                    val isActive = pooledTab.id == activeTab.id
                                    val scrollStates = remember(pooledTab.id) {
                                        tabScrollStates.getOrPut(pooledTab.id) { TabScrollStates() }
                                    }
                                    ActiveTabCanvas(
                                        tab = pooledTab,
                                        isActive = isActive,
                                        activeEditorValueFlow = viewModel.activeEditorValue,
                                        perfLogger = if (isActive) viewModel.perfLogger else null,
                                        fontSizeSp = editorFontSizeSp,
                                        autoIndent = editorAutoIndent,
                                        autoPair = editorAutoPair,
                                        isFindBarOpen = isActive && isFindBarOpen,
                                        isReplaceExpanded = isReplaceExpanded,
                                        replaceQuery = replaceQuery,
                                        findMatchCount = findMatchCount,
                                        hasExternalChange = externalChangeTabId == pooledTab.id,
                                        reducedMotion = reducedMotion,
                                        verticalScrollState = scrollStates.vertical,
                                        horizontalScrollState = scrollStates.horizontal,
                                        lazyListState = scrollStates.lazyList,
                                        lineHighlightCacheByLang = lineHighlightCacheByLang,
                                        onFindQueryChange = { viewModel.setActiveTabFindQuery(it) },
                                        onReplaceQueryChange = { replaceQuery = it },
                                        onToggleMatchCase = { viewModel.toggleActiveTabFindMatchCase() },
                                        onToggleWholeWord = { viewModel.toggleActiveTabFindWholeWord() },
                                        onToggleUseRegex = { viewModel.toggleActiveTabFindUseRegex() },
                                        onToggleReplaceExpanded = { isReplaceExpanded = !isReplaceExpanded },
                                        onReplaceNext = {
                                            viewModel.replaceNextMatchInActiveTab(pooledTab.findQuery, replaceQuery)
                                        },
                                        onReplaceAll = {
                                            viewModel.replaceAllMatchesInActiveTab(pooledTab.findQuery, replaceQuery)
                                        },
                                        onStepFindMatch = { delta ->
                                            viewModel.stepActiveTabFindMatch(delta, findMatchCount)
                                        },
                                        onCloseFindBar = {
                                            isFindBarOpen = false
                                            isReplaceExpanded = false
                                            viewModel.setActiveTabFindQuery("")
                                        },
                                        onReloadExternalChange = {
                                            viewModel.reloadFromExternalChange(pooledTab.id)
                                        },
                                        onDismissExternalChange = {
                                            viewModel.dismissExternalChangeNotice()
                                        },
                                        onValueChange = { viewModel.updateActiveTabValue(it) },
                                        onFindMatchesCountChanged = { count ->
                                            if (isActive) {
                                                findMatchCount = count
                                            }
                                        },
                                        onGoToLineClick = { showGoToLineDialog = true },
                                        onOpenOutline = openOutlineSheet,
                                        onToggleLineEnding = { viewModel.convertActiveTabLineEnding() },
                                        onUndo = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.undoActiveTab()
                                        },
                                        onRedo = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.redoActiveTab()
                                        },
                                        onToggleWordWrap = { viewModel.toggleActiveTabWordWrap() },
                                        onOpenFind = { isFindBarOpen = true },
                                        onOpenExternally = {
                                            FileOpener.openFile(
                                                context,
                                                File(pooledTab.id),
                                                workspacePath = pooledTab.workspacePath
                                            )
                                        },
                                        onShareFile = {
                                            FileOpener.shareFile(
                                                context,
                                                File(pooledTab.id),
                                                workspacePath = pooledTab.workspacePath
                                            )
                                        },
                                        onCloseTab = { requestCloseTab(pooledTab) },
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                            .zIndex(if (isActive) 1f else 0f)
                                            .graphicsLayer { alpha = if (isActive) 1f else 0f }
                                            .focusProperties { canFocus = isActive }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Compact/medium screen start-edge Code Editor Hamburger Drawer overlay (no ModalBottomSheet).
        if (!isWideLayout) {
            CodeEditorCompactDrawerOverlay(
                visible = isCompactExplorerOpen,
                reducedMotion = reducedMotion,
                onDismiss = { isCompactExplorerOpen = false }
            ) {
                CodeEditorSidebar(
                    availableWorkspaces = availableWorkspaces,
                    selectedWorkspace = selectedWorkspace,
                    explorerSubpath = explorerSubpath,
                    explorerEntries = explorerEntries,
                    isExplorerLoading = isExplorerLoading,
                    showHiddenFiles = showHiddenFiles,
                    openTabs = openTabs,
                    activeTabId = activeTabId,
                    activeTab = activeTab,
                    isActiveTabReadable = isActiveTabReadable,
                    isMarkdownFile = isActiveTabMarkdown,
                    autoIndent = editorAutoIndent,
                    autoPair = editorAutoPair,
                    fontSizeSp = editorFontSizeSp,
                    showCloseButton = true,
                    reducedMotion = reducedMotion,
                    onCloseSidebar = { isCompactExplorerOpen = false },
                    onOpenAppDrawer = onOpenDrawer,
                    onSelectWorkspace = { viewModel.selectWorkspace(it) },
                    onNavigateUp = { viewModel.navigateExplorerUp() },
                    onNavigateSubpath = { viewModel.navigateExplorer(it) },
                    onOpenFile = { entry ->
                        viewModel.openFile(entry)
                        closeCompactExplorerIfNeeded()
                    },
                    onSelectTab = { tab ->
                        viewModel.selectTab(tab.id)
                        closeCompactExplorerIfNeeded()
                    },
                    onSaveTabById = { viewModel.saveTabById(it) },
                    onSaveAllDirtyTabs = { viewModel.saveAllDirtyTabs() },
                    onCloseTab = { requestCloseTab(it) },
                    onCloseAllTabs = { requestCloseAllTabs() },
                    onRequestNewFile = { showNewFileDialog = true },
                    onRequestNewFolder = { showNewFolderDialog = true },
                    onToggleHiddenFiles = { viewModel.toggleShowHiddenFiles() },
                    onRefresh = { viewModel.refreshWorkspaces() },
                    onRequestRename = { pendingRenameEntry = it },
                    onRequestDelete = { pendingDeleteEntry = it },
                    onCopyPathFeedback = { msg ->
                        coroutineScope.launch { snackbarHostState.showSnackbar(msg) }
                    },
                    onOpenFindReplace = {
                        isFindBarOpen = true
                        closeCompactExplorerIfNeeded()
                    },
                    onOpenGoToLine = {
                        showGoToLineDialog = true
                        closeCompactExplorerIfNeeded()
                    },
                    onOpenOutline = {
                        closeCompactExplorerIfNeeded()
                        openOutlineSheet()
                    },
                    onOpenMarkdownPreview = {
                        closeCompactExplorerIfNeeded()
                        showMarkdownPreviewSheet = true
                    },
                    onToggleWordWrap = { viewModel.toggleActiveTabWordWrap() },
                    onToggleAutoIndent = { viewModel.toggleEditorAutoIndent() },
                    onToggleAutoPair = { viewModel.toggleEditorAutoPair() },
                    onRun = {
                        closeCompactExplorerIfNeeded()
                        handleRunClick()
                    },
                    onAdjustFontSize = { viewModel.adjustFontSize(it) },
                    onOpenPerfLogs = {
                        closeCompactExplorerIfNeeded()
                        showPerfLogsSheet = true
                    }
                )
            }
        }

        if (showOutlineSheet && activeTab != null && isActiveTabReadable) {
            CodeOutlineBottomSheet(
                fileName = activeTab.fileItem.name,
                symbols = outlineSymbols,
                isLoading = isOutlineLoading,
                onSelectSymbol = { symbol ->
                    showOutlineSheet = false
                    viewModel.goToLineInActiveTab(symbol.line)
                },
                onRefresh = { viewModel.refreshActiveTabOutline() },
                onDismiss = { showOutlineSheet = false }
            )
        }

        if (showMarkdownPreviewSheet && activeTab != null && isActiveTabReadable) {
            MarkdownPreviewSheetHost(
                fileName = activeTab.fileItem.name,
                activeEditorValueFlow = viewModel.activeEditorValue,
                onDismiss = { showMarkdownPreviewSheet = false }
            )
        }

        if (showPerfLogsSheet) {
            ChatLoggerSheet(onDismiss = { showPerfLogsSheet = false })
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
            // Collect full server state (including logs) ONLY while WebPreviewSheet is open.
            val fullServerState by viewModel.webDevServerState.collectAsState()
            WebPreviewSheet(
                serverState = fullServerState,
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
                icon = Icons.Rounded.NoteAdd,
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
                icon = Icons.Rounded.CreateNewFolder,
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

        pendingRenameEntry?.let { entry ->
            RenameEntryDialog(
                entry = entry,
                onConfirm = { newName ->
                    pendingRenameEntry = null
                    viewModel.renameEntry(entry, newName)
                },
                onDismiss = { pendingRenameEntry = null }
            )
        }

        if (showGoToLineDialog && activeTab != null) {
            val totalLines = remember(activeTab.id, showGoToLineDialog) {
                val text = viewModel.activeEditorValue.value.text
                if (text.isEmpty()) 1 else 1 + text.count { it == '\n' }
            }
            GoToLineDialog(
                totalLines = totalLines,
                onConfirm = { line ->
                    showGoToLineDialog = false
                    viewModel.goToLineInActiveTab(line)
                },
                onDismiss = { showGoToLineDialog = false }
            )
        }

        pendingCloseTab?.let { dirtyTab ->
            PendingCloseTabDialog(
                dirtyTab = dirtyTab,
                onDiscard = {
                    pendingCloseTab = null
                    viewModel.closeTab(dirtyTab.id)
                },
                onSaveAndClose = {
                    pendingCloseTab = null
                    // Save directly by tabId without switching the active tab.
                    viewModel.saveTabById(dirtyTab.id) { res ->
                        if (res.isSuccess) {
                            viewModel.closeTab(dirtyTab.id)
                        }
                    }
                },
                onDismiss = { pendingCloseTab = null }
            )
        }

        pendingCloseMultiple?.let { request ->
            val targetTabs = when (request) {
                is CloseMultipleTabsRequest.CloseOthers -> openTabs.filter { it.id != request.keepTab.id && it.isDirty }
                CloseMultipleTabsRequest.CloseAll -> openTabs.filter { it.isDirty }
            }
            PendingCloseMultipleTabsDialog(
                dirtyCount = targetTabs.size,
                isCloseAll = request is CloseMultipleTabsRequest.CloseAll,
                onDiscard = {
                    pendingCloseMultiple = null
                    when (request) {
                        is CloseMultipleTabsRequest.CloseOthers -> viewModel.closeOtherTabs(request.keepTab.id)
                        CloseMultipleTabsRequest.CloseAll -> viewModel.closeAllTabs()
                    }
                },
                onSaveAndClose = {
                    pendingCloseMultiple = null
                    if (targetTabs.isEmpty()) {
                        when (request) {
                            is CloseMultipleTabsRequest.CloseOthers -> viewModel.closeOtherTabs(request.keepTab.id)
                            CloseMultipleTabsRequest.CloseAll -> viewModel.closeAllTabs()
                        }
                    } else {
                        var remaining = targetTabs.size
                        var allSucceeded = true
                        for (t in targetTabs) {
                            viewModel.saveTabById(t.id) { res ->
                                if (res.isFailure) allSucceeded = false
                                remaining--
                                if (remaining == 0 && allSucceeded) {
                                    when (request) {
                                        is CloseMultipleTabsRequest.CloseOthers ->
                                            viewModel.closeOtherTabs(request.keepTab.id)
                                        CloseMultipleTabsRequest.CloseAll ->
                                            viewModel.closeAllTabs()
                                    }
                                }
                            }
                        }
                    }
                },
                onDismiss = { pendingCloseMultiple = null }
            )
        }

        pendingDeleteEntry?.let { entry ->
            PendingDeleteEntryDialog(
                entry = entry,
                onConfirm = {
                    pendingDeleteEntry = null
                    viewModel.deleteEntry(entry)
                },
                onDismiss = { pendingDeleteEntry = null }
            )
        }

        if (showNoWebProjectDialog) {
            NoWebProjectDialog(
                onDismiss = { showNoWebProjectDialog = false }
            )
        }
    }
}

@Composable
private fun MarkdownPreviewSheetHost(
    fileName: String,
    activeEditorValueFlow: StateFlow<TextFieldValue>,
    onDismiss: () -> Unit
) {
    val editorValue by activeEditorValueFlow.collectAsState()
    MarkdownPreviewBottomSheet(
        fileName = fileName,
        markdownText = editorValue.text,
        onDismiss = onDismiss
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EditorTabStrip(
    tabs: List<EditorTab>,
    activeTabId: String?,
    reducedMotion: Boolean,
    onSelectTab: (EditorTab) -> Unit,
    onSaveTab: (EditorTab) -> Unit,
    onReloadTab: (EditorTab) -> Unit,
    onCloseTab: (EditorTab) -> Unit,
    onCloseOtherTabs: (EditorTab) -> Unit,
    onCloseSavedTabs: () -> Unit,
    onCloseAllTabs: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    var contextMenuTabId by remember { mutableStateOf<String?>(null) }

    val duplicateNames = remember(tabs) {
        val counts = HashMap<String, Int>(tabs.size)
        for (t in tabs) {
            counts[t.fileItem.name] = (counts[t.fileItem.name] ?: 0) + 1
        }
        counts.filterValues { it > 1 }.keys
    }

    LaunchedEffect(activeTabId, tabs.size) {
        val targetId = activeTabId ?: return@LaunchedEffect
        val idx = tabs.indexOfFirst { it.id == targetId }
        if (idx >= 0) {
            if (reducedMotion) {
                listState.scrollToItem(idx)
            } else {
                listState.animateScrollToItem(idx)
            }
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            LazyRow(
                state = listState,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(tabs, key = { it.id }) { tab ->
                    val isSelected = tab.id == activeTabId
                    val interactionSource = remember { MutableInteractionSource() }
                    val isPressed by interactionSource.collectIsPressedAsState()
                    val pressScale by animateFloatAsState(
                        targetValue = if (isPressed && !reducedMotion) 0.96f else 1f,
                        animationSpec = AgyMotion.buttonSquish(),
                        label = "tabPressScale"
                    )
                    val containerColor by animateColorAsState(
                        targetValue = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        animationSpec = AgyMotion.effectsFastSpec(reducedMotion),
                        label = "tabBg"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        animationSpec = AgyMotion.effectsFastSpec(reducedMotion),
                        label = "tabFg"
                    )
                    val tabCornerRadius by animateDpAsState(
                        targetValue = if (isSelected) 16.dp else 10.dp,
                        animationSpec = AgyMotion.spatialFastSpec(reducedMotion),
                        label = "tabCorner"
                    )
                    val shape = if (isSelected && tabCornerRadius == 16.dp) {
                        TAB_SELECTED_SHAPE
                    } else if (!isSelected && tabCornerRadius == 10.dp) {
                        TAB_UNSELECTED_SHAPE
                    } else {
                        RoundedCornerShape(tabCornerRadius)
                    }
                    val ext = tab.fileItem.extension.ifBlank {
                        tab.fileItem.name.substringAfterLast('.', "")
                    }
                    val (fileIcon, fileTint) = semanticFileIconAndTint(ext)
                    val disambigDir = if (tab.fileItem.name in duplicateNames) {
                        remember(tab.id, tab.workspacePath) {
                            computeRelativeDirForTab(tab).ifEmpty { "/" }.substringAfterLast('/')
                        }
                    } else {
                        ""
                    }

                    Box {
                        Surface(
                            shape = shape,
                            color = containerColor,
                            contentColor = contentColor,
                            border = if (isSelected) {
                                BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                            } else {
                                null
                            },
                            modifier = Modifier
                                .graphicsLayer {
                                    scaleX = pressScale
                                    scaleY = pressScale
                                }
                                .clip(shape)
                                .combinedClickable(
                                    interactionSource = interactionSource,
                                    indication = LocalIndication.current,
                                    onClick = { onSelectTab(tab) },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        contextMenuTabId = tab.id
                                    }
                                )
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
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
                                if (disambigDir.isNotEmpty()) {
                                    Text(
                                        text = disambigDir,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = contentColor.copy(alpha = 0.72f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                AnimatedVisibility(
                                    visible = tab.isDirty,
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
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.tertiary)
                                    )
                                }
                                IconButton(
                                    onClick = { onCloseTab(tab) },
                                    modifier = Modifier
                                        .size(26.dp)
                                        .minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Close ${tab.fileItem.name}",
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }

                        if (contextMenuTabId == tab.id) {
                            DropdownMenu(
                                expanded = true,
                                onDismissRequest = { contextMenuTabId = null }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Save") },
                                    leadingIcon = { Icon(Icons.Rounded.Save, contentDescription = null) },
                                    enabled = tab.isDirty && !tab.isSaving,
                                    onClick = {
                                        contextMenuTabId = null
                                        onSaveTab(tab)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Reload") },
                                    leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                                    onClick = {
                                        contextMenuTabId = null
                                        onReloadTab(tab)
                                    }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Close") },
                                    leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null) },
                                    onClick = {
                                        contextMenuTabId = null
                                        onCloseTab(tab)
                                    }
                                )
                                if (tabs.size > 1) {
                                    DropdownMenuItem(
                                        text = { Text("Close Others") },
                                        leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null) },
                                        onClick = {
                                            contextMenuTabId = null
                                            onCloseOtherTabs(tab)
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Close Saved") },
                                    leadingIcon = { Icon(Icons.Rounded.DoneAll, contentDescription = null) },
                                    onClick = {
                                        contextMenuTabId = null
                                        onCloseSavedTabs()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Close All") },
                                    leadingIcon = { Icon(Icons.Rounded.DeleteSweep, contentDescription = null) },
                                    onClick = {
                                        contextMenuTabId = null
                                        onCloseAllTabs()
                                    }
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
    isActive: Boolean,
    activeEditorValueFlow: StateFlow<TextFieldValue>,
    perfLogger: EditorPerfLogger?,
    fontSizeSp: Float,
    autoIndent: Boolean,
    autoPair: Boolean,
    isFindBarOpen: Boolean,
    isReplaceExpanded: Boolean,
    replaceQuery: String,
    findMatchCount: Int,
    hasExternalChange: Boolean,
    reducedMotion: Boolean,
    verticalScrollState: ScrollState,
    horizontalScrollState: ScrollState,
    lazyListState: LazyListState,
    lineHighlightCacheByLang: MutableMap<String, MutableMap<String, AnnotatedString>>,
    onFindQueryChange: (String) -> Unit,
    onReplaceQueryChange: (String) -> Unit,
    onToggleMatchCase: () -> Unit,
    onToggleWholeWord: () -> Unit,
    onToggleUseRegex: () -> Unit,
    onToggleReplaceExpanded: () -> Unit,
    onReplaceNext: () -> Unit,
    onReplaceAll: () -> Unit,
    onStepFindMatch: (Int) -> Unit,
    onCloseFindBar: () -> Unit,
    onReloadExternalChange: () -> Unit,
    onDismissExternalChange: () -> Unit,
    onValueChange: (TextFieldValue) -> Unit,
    onFindMatchesCountChanged: (Int) -> Unit,
    onGoToLineClick: () -> Unit,
    onOpenOutline: () -> Unit,
    onToggleLineEnding: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleWordWrap: () -> Unit,
    onOpenFind: () -> Unit,
    onOpenExternally: () -> Unit,
    onShareFile: () -> Unit,
    onCloseTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val isEditable = !tab.isLoading && !tab.isBinary && !tab.isTruncated && tab.error == null

    Column(modifier = modifier) {
        if (tab.isLoading || tab.isSaving) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = colorScheme.primary
            )
        }

        // Expressive M3E Truncated Read-Only Banner
        AnimatedVisibility(
            visible = tab.isTruncated && tab.error == null && !tab.isBinary,
            enter = if (reducedMotion) EnterTransition.None else {
                expandVertically(AgyMotion.spatialDefaultSpec(reducedMotion)) +
                    fadeIn(AgyMotion.effectsFastSpec(reducedMotion))
            },
            exit = if (reducedMotion) ExitTransition.None else {
                shrinkVertically(AgyMotion.spatialDefaultSpec(reducedMotion)) +
                    fadeOut(AgyMotion.effectsFastSpec(reducedMotion))
            }
        ) {
            Surface(
                shape = BANNER_SHAPE,
                color = colorScheme.secondaryContainer,
                contentColor = colorScheme.onSecondaryContainer,
                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Read-only preview (file exceeds 256 KB: ${formatBytes(tab.fileItem.sizeBytes)})",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalButton(
                        onClick = onOpenExternally,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = colorScheme.surfaceContainerLowest,
                            contentColor = colorScheme.onSurface
                        ),
                        modifier = Modifier.defaultMinSize(minHeight = 32.dp)
                    ) {
                        Text(
                            text = "Open Externally",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Expressive M3E External File Changed Banner
        AnimatedVisibility(
            visible = hasExternalChange && !tab.isLoading && tab.error == null && !tab.isBinary,
            enter = if (reducedMotion) EnterTransition.None else {
                expandVertically(AgyMotion.spatialDefaultSpec(reducedMotion)) +
                    fadeIn(AgyMotion.effectsFastSpec(reducedMotion))
            },
            exit = if (reducedMotion) ExitTransition.None else {
                shrinkVertically(AgyMotion.spatialDefaultSpec(reducedMotion)) +
                    fadeOut(AgyMotion.effectsFastSpec(reducedMotion))
            }
        ) {
            Surface(
                shape = BANNER_SHAPE,
                color = colorScheme.tertiaryContainer,
                contentColor = colorScheme.onTertiaryContainer,
                border = BorderStroke(1.dp, colorScheme.tertiary.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = null,
                        tint = colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Text(
                            text = "File updated on disk",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onTertiaryContainer
                        )
                        if (tab.isDirty) {
                            Text(
                                text = "Reloading replaces your unsaved edits",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
                            )
                        }
                    }
                    FilledTonalButton(
                        onClick = onReloadExternalChange,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = colorScheme.tertiary,
                            contentColor = colorScheme.onTertiary
                        ),
                        modifier = Modifier.defaultMinSize(minHeight = 32.dp)
                    ) {
                        Text(
                            text = "Reload",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    TextButton(
                        onClick = onDismissExternalChange,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = colorScheme.onTertiaryContainer
                        ),
                        modifier = Modifier.defaultMinSize(minHeight = 32.dp)
                    ) {
                        Text(
                            text = "Keep Mine",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = isFindBarOpen && !tab.isLoading && !tab.isBinary && tab.error == null,
            enter = if (reducedMotion) EnterTransition.None else {
                expandVertically(AgyMotion.spatialDefaultSpec(reducedMotion)) +
                    fadeIn(AgyMotion.effectsFastSpec(reducedMotion))
            },
            exit = if (reducedMotion) ExitTransition.None else {
                shrinkVertically(AgyMotion.spatialDefaultSpec(reducedMotion)) +
                    fadeOut(AgyMotion.effectsFastSpec(reducedMotion))
            }
        ) {
            FindAndReplaceBar(
                query = tab.findQuery,
                replaceQuery = replaceQuery,
                matchCase = tab.findMatchCase,
                wholeWord = tab.findWholeWord,
                useRegex = tab.findUseRegex,
                isReplaceExpanded = isReplaceExpanded,
                isEditable = isEditable,
                activeMatchIndex = tab.activeFindMatchIndex,
                totalMatches = findMatchCount,
                reducedMotion = reducedMotion,
                onQueryChange = onFindQueryChange,
                onReplaceQueryChange = onReplaceQueryChange,
                onToggleMatchCase = onToggleMatchCase,
                onToggleWholeWord = onToggleWholeWord,
                onToggleUseRegex = onToggleUseRegex,
                onToggleReplaceExpanded = onToggleReplaceExpanded,
                onReplaceNext = onReplaceNext,
                onReplaceAll = onReplaceAll,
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
                        LoadingMorphIndicator(
                            size = 36.dp,
                            contentDescription = "Opening ${tab.fileItem.name}"
                        )
                        Text(
                            text = "Opening ${tab.fileItem.name}…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant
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
                        shape = STATUS_CARD_SHAPE,
                        color = colorScheme.errorContainer,
                        border = BorderStroke(1.dp, colorScheme.error.copy(alpha = 0.3f))
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = colorScheme.error.copy(alpha = 0.16f),
                                contentColor = colorScheme.error,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Unable to Open File",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onErrorContainer
                            )
                            Text(
                                text = tab.error,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onErrorContainer
                            )
                            FilledTonalButton(
                                onClick = onCloseTab,
                                shape = CircleShape,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = colorScheme.surfaceContainerLowest,
                                    contentColor = colorScheme.error
                                )
                            ) {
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
                        shape = STATUS_CARD_SHAPE,
                        color = colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.55f))
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = colorScheme.primaryContainer,
                                contentColor = colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(52.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.InsertDriveFile,
                                        contentDescription = null,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Binary File",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${tab.fileItem.name} (${formatBytes(tab.fileItem.sizeBytes)}) cannot be edited as plain text.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onOpenExternally,
                                    shape = CircleShape
                                ) {
                                    Text("Open Externally")
                                }
                                OutlinedButton(
                                    onClick = onShareFile,
                                    shape = CircleShape
                                ) {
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
                val normalizedLang = remember(extension) {
                    resolveHighlightLanguageConfig(extension).normalizedLanguage
                }
                val sharedLineCache = remember(lineHighlightCacheByLang, normalizedLang) {
                    lineHighlightCacheByLang.getOrPut(normalizedLang) { createCodeHighlightLineCache() }
                }

                ActiveEditorSurface(
                    isActive = isActive,
                    activeEditorValueFlow = activeEditorValueFlow,
                    perfLogger = perfLogger,
                    debugFileLabel = tab.fileItem.name,
                    onValueChange = onValueChange,
                    extension = extension,
                    wordWrap = tab.wordWrap,
                    enabled = isActive && !tab.isTruncated && !tab.isSaving,
                    findQuery = if (isFindBarOpen) tab.findQuery else "",
                    activeFindMatchIndex = tab.activeFindMatchIndex,
                    findMatchCase = tab.findMatchCase,
                    findWholeWord = tab.findWholeWord,
                    findUseRegex = tab.findUseRegex,
                    autoIndent = autoIndent,
                    autoPair = autoPair,
                    onFindMatchesCountChanged = onFindMatchesCountChanged,
                    fontSizeSp = fontSizeSp,
                    onGoToLineClick = onGoToLineClick,
                    onOpenOutline = onOpenOutline,
                    onToggleLineEnding = onToggleLineEnding,
                    canUndo = tab.canUndoSnapshot || tab.canUndo,
                    canRedo = tab.canRedoSnapshot || tab.canRedo,
                    onUndo = onUndo,
                    onRedo = onRedo,
                    onToggleWordWrap = onToggleWordWrap,
                    onOpenFind = onOpenFind,
                    sharedLineCache = sharedLineCache,
                    verticalScrollState = verticalScrollState,
                    horizontalScrollState = horizontalScrollState,
                    lazyListState = lazyListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )
            }
        }
    }
}

/**
 * Non-inline restartable scope so collecting [activeEditorValueFlow] on keystrokes
 * only recomposes the editor surface and never invalidates [ActiveTabCanvas] or siblings.
 */
@Composable
private fun ActiveEditorSurface(
    isActive: Boolean,
    activeEditorValueFlow: StateFlow<TextFieldValue>,
    perfLogger: EditorPerfLogger?,
    debugFileLabel: String,
    onValueChange: (TextFieldValue) -> Unit,
    extension: String,
    wordWrap: Boolean,
    enabled: Boolean,
    findQuery: String,
    activeFindMatchIndex: Int,
    findMatchCase: Boolean,
    findWholeWord: Boolean,
    findUseRegex: Boolean,
    autoIndent: Boolean,
    autoPair: Boolean,
    onFindMatchesCountChanged: (Int) -> Unit,
    fontSizeSp: Float,
    onGoToLineClick: () -> Unit,
    onOpenOutline: () -> Unit,
    onToggleLineEnding: () -> Unit,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onToggleWordWrap: () -> Unit,
    onOpenFind: () -> Unit,
    sharedLineCache: MutableMap<String, AnnotatedString>,
    verticalScrollState: ScrollState,
    horizontalScrollState: ScrollState,
    lazyListState: LazyListState,
    modifier: Modifier = Modifier
) {
    var frozenValue by remember { mutableStateOf(activeEditorValueFlow.value) }
    val editorValue = if (isActive) {
        val collected by activeEditorValueFlow.collectAsState()
        if (frozenValue !== collected) {
            frozenValue = collected
        }
        collected
    } else {
        frozenValue
    }

    LaunchedEffect(isActive, debugFileLabel) {
        if (isActive && perfLogger != null) {
            withFrameNanos { }
            var lineCount = 1
            val txt = editorValue.text
            for (i in txt.indices) {
                if (txt[i] == '\n') lineCount++
            }
            perfLogger.markFirstLayoutAfterSwitch(
                fileName = debugFileLabel,
                chars = txt.length,
                lines = lineCount
            )
        }
    }

    VisualCodeEditor(
        value = editorValue,
        onValueChange = onValueChange,
        extension = extension,
        wordWrap = wordWrap,
        enabled = enabled,
        findQuery = findQuery,
        activeFindMatchIndex = activeFindMatchIndex,
        onFindMatchesCountChanged = onFindMatchesCountChanged,
        fontSizeSp = fontSizeSp,
        onGoToLineClick = onGoToLineClick,
        sharedLineCache = sharedLineCache,
        verticalScrollState = verticalScrollState,
        horizontalScrollState = horizontalScrollState,
        perfLogger = perfLogger,
        debugFileLabel = debugFileLabel,
        lazyListState = lazyListState,
        canUndo = canUndo,
        canRedo = canRedo,
        onUndo = onUndo,
        onRedo = onRedo,
        onToggleWordWrap = onToggleWordWrap,
        onOpenFind = onOpenFind,
        findMatchCase = findMatchCase,
        findWholeWord = findWholeWord,
        findUseRegex = findUseRegex,
        autoIndent = autoIndent,
        autoPair = autoPair,
        onOpenOutline = onOpenOutline,
        onToggleLineEnding = onToggleLineEnding,
        modifier = modifier
    )
}

@Composable
private fun FindAndReplaceBar(
    query: String,
    replaceQuery: String,
    matchCase: Boolean,
    wholeWord: Boolean,
    useRegex: Boolean,
    isReplaceExpanded: Boolean,
    isEditable: Boolean,
    activeMatchIndex: Int,
    totalMatches: Int,
    reducedMotion: Boolean,
    onQueryChange: (String) -> Unit,
    onReplaceQueryChange: (String) -> Unit,
    onToggleMatchCase: () -> Unit,
    onToggleWholeWord: () -> Unit,
    onToggleUseRegex: () -> Unit,
    onToggleReplaceExpanded: () -> Unit,
    onReplaceNext: () -> Unit,
    onReplaceAll: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        color = colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Surface(
                shape = FIND_CARD_SHAPE,
                color = colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Row 1: M3E Pill Search Input + Navigation + ReplaceToggle + Close
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            shape = FIND_INPUT_SHAPE,
                            color = colorScheme.surfaceContainer,
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 40.dp)
                                    .padding(start = 10.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                BasicTextField(
                                    value = query,
                                    onValueChange = onQueryChange,
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(
                                        onSearch = {
                                            if (totalMatches > 0) onNext()
                                        }
                                    ),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(colorScheme.primary),
                                    decorationBox = { innerTextField ->
                                        Box(contentAlignment = Alignment.CenterStart) {
                                            if (query.isEmpty()) {
                                                Text(
                                                    text = "Find in file…",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                                )
                                            }
                                            innerTextField()
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(vertical = 8.dp)
                                )
                                if (query.isNotEmpty()) {
                                    val displayIndex = if (totalMatches == 0) {
                                        0
                                    } else {
                                        (activeMatchIndex + 1).coerceIn(1, totalMatches)
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = if (totalMatches == 0) {
                                            colorScheme.errorContainer
                                        } else {
                                            colorScheme.secondaryContainer
                                        },
                                        contentColor = if (totalMatches == 0) {
                                            colorScheme.onErrorContainer
                                        } else {
                                            colorScheme.onSecondaryContainer
                                        }
                                    ) {
                                        Text(
                                            text = "$displayIndex/$totalMatches",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = MonospaceFontFamily,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onQueryChange("") },
                                        modifier = Modifier
                                            .size(32.dp)
                                            .minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Clear find query",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        IconButton(
                            onClick = onPrevious,
                            enabled = totalMatches > 0,
                            modifier = Modifier
                                .size(40.dp)
                                .minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowUp,
                                contentDescription = "Previous match",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = onNext,
                            enabled = totalMatches > 0,
                            modifier = Modifier
                                .size(40.dp)
                                .minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Next match",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        if (isEditable) {
                            IconButton(
                                onClick = onToggleReplaceExpanded,
                                modifier = Modifier
                                    .size(40.dp)
                                    .minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FindReplace,
                                    contentDescription = if (isReplaceExpanded) "Hide replace" else "Show replace",
                                    tint = if (isReplaceExpanded) colorScheme.primary else colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier
                                .size(40.dp)
                                .minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close find bar",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Row 2: M3E Filter Toggle Chips (Match Case, Whole Word, Regex)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FindFilterChip(
                            label = "Aa",
                            description = "Match case",
                            selected = matchCase,
                            onClick = onToggleMatchCase
                        )
                        FindFilterChip(
                            label = "W",
                            description = "Whole word",
                            selected = wholeWord,
                            onClick = onToggleWholeWord
                        )
                        FindFilterChip(
                            label = ".*",
                            description = "Regular expression",
                            selected = useRegex,
                            onClick = onToggleUseRegex
                        )
                    }

                    // Row 3: Replace (when expanded & editable)
                    AnimatedVisibility(
                        visible = isReplaceExpanded && isEditable,
                        enter = if (reducedMotion) EnterTransition.None else {
                            expandVertically(AgyMotion.spatialDefaultSpec(reducedMotion)) +
                                fadeIn(AgyMotion.effectsFastSpec(reducedMotion))
                        },
                        exit = if (reducedMotion) ExitTransition.None else {
                            shrinkVertically(AgyMotion.spatialDefaultSpec(reducedMotion)) +
                                fadeOut(AgyMotion.effectsFastSpec(reducedMotion))
                        }
                    ) {
                        val canReplace = query.isNotEmpty() && totalMatches > 0
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                shape = FIND_INPUT_SHAPE,
                                color = colorScheme.surfaceContainer,
                                modifier = Modifier.weight(1f)
                            ) {
                                BasicTextField(
                                    value = replaceQuery,
                                    onValueChange = onReplaceQueryChange,
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(
                                        onDone = {
                                            if (canReplace) onReplaceNext()
                                        }
                                    ),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = colorScheme.onSurface
                                    ),
                                    cursorBrush = SolidColor(colorScheme.primary),
                                    decorationBox = { innerTextField ->
                                        Box(contentAlignment = Alignment.CenterStart) {
                                            if (replaceQuery.isEmpty()) {
                                                Text(
                                                    text = "Replace with…",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                                )
                                            }
                                            innerTextField()
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 40.dp)
                                        .padding(horizontal = 12.dp, vertical = 9.dp)
                                )
                            }
                            FilledTonalButton(
                                onClick = onReplaceNext,
                                enabled = canReplace,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.defaultMinSize(minHeight = 36.dp)
                            ) {
                                Text(
                                    text = "Replace",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Button(
                                onClick = onReplaceAll,
                                enabled = canReplace,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.defaultMinSize(minHeight = 36.dp)
                            ) {
                                Text(
                                    text = "All",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.4f))
        }
    }
}

@Composable
private fun FindFilterChip(
    label: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val containerColor by animateColorAsState(
        targetValue = if (selected) colorScheme.primaryContainer else colorScheme.surfaceContainer,
        animationSpec = AgyMotion.effectsFast(),
        label = "findChipBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) colorScheme.onPrimaryContainer else colorScheme.onSurfaceVariant,
        animationSpec = AgyMotion.effectsFast(),
        label = "findChipFg"
    )

    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        border = if (selected) {
            BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.45f))
        } else {
            BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.35f))
        },
        modifier = Modifier
            .defaultMinSize(minHeight = 32.dp)
            .minimumInteractiveComponentSize()
            .semantics {
                role = Role.Checkbox
                contentDescription = description
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = MonospaceFontFamily,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyEditorWelcomeState(
    availableWorkspaces: List<WorkspaceFolder>,
    selectedWorkspace: WorkspaceFolder?,
    hasDetectedProjects: Boolean,
    explorerSubpath: String,
    explorerEntries: List<WorkspaceFileItem>,
    isExplorerLoading: Boolean,
    reducedMotion: Boolean,
    onSelectWorkspace: (WorkspaceFolder) -> Unit,
    onBrowseExplorer: () -> Unit,
    onNewFile: () -> Unit,
    onRunPreview: () -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateSubpath: (String) -> Unit,
    onOpenFile: (WorkspaceFileItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val displayEntries = remember(explorerEntries) { explorerEntries.take(WELCOME_ENTRIES_LIMIT) }
    var workspaceMenuExpanded by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Surface(
            shape = HERO_CARD_SHAPE,
            color = colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                colorScheme.primaryContainer.copy(alpha = 0.28f),
                                colorScheme.secondaryContainer.copy(alpha = 0.12f),
                                Color.Transparent
                            )
                        )
                    )
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box {
                            Surface(
                                onClick = {
                                    if (availableWorkspaces.isNotEmpty()) {
                                        workspaceMenuExpanded = true
                                    } else {
                                        onBrowseExplorer()
                                    }
                                },
                                shape = CircleShape,
                                color = colorScheme.secondaryContainer,
                                contentColor = colorScheme.onSecondaryContainer,
                                modifier = Modifier.defaultMinSize(minHeight = 36.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Folder,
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
                                    if (availableWorkspaces.isNotEmpty()) {
                                        Icon(
                                            imageVector = Icons.Rounded.ArrowDropDown,
                                            contentDescription = "Switch workspace",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }

                            DropdownMenu(
                                expanded = workspaceMenuExpanded,
                                onDismissRequest = { workspaceMenuExpanded = false }
                            ) {
                                availableWorkspaces.forEach { ws ->
                                    key(ws.path) {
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
                                                            color = colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Rounded.Folder,
                                                    contentDescription = null,
                                                    tint = if (isCurrent) colorScheme.primary else colorScheme.onSurfaceVariant
                                                )
                                            },
                                            trailingIcon = if (isCurrent) {
                                                { Icon(Icons.Rounded.Check, contentDescription = null) }
                                            } else null,
                                            onClick = {
                                                workspaceMenuExpanded = false
                                                onSelectWorkspace(ws)
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (hasDetectedProjects) {
                            Surface(
                                shape = CircleShape,
                                color = colorScheme.tertiaryContainer,
                                contentColor = colorScheme.onTertiaryContainer,
                                modifier = Modifier.defaultMinSize(minHeight = 36.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Public,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "Web Project Ready",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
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
                            color = colorScheme.onSurfaceVariant
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onBrowseExplorer,
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Browse Explorer")
                        }
                        FilledTonalButton(
                            onClick = onNewFile,
                            enabled = selectedWorkspace != null,
                            shape = CircleShape,
                            modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NoteAdd,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("New File")
                        }
                        if (hasDetectedProjects) {
                            OutlinedButton(
                                onClick = onRunPreview,
                                shape = CircleShape,
                                modifier = Modifier.defaultMinSize(minHeight = 44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Live Preview")
                            }
                        }
                    }
                }
            }
        }

        if (selectedWorkspace != null) {
            Surface(
                shape = DIRECTORY_CARD_SHAPE,
                color = colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(vertical = 10.dp)) {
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
                                modifier = Modifier
                                    .size(36.dp)
                                    .minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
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
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (explorerEntries.isNotEmpty()) {
                            Surface(
                                shape = CircleShape,
                                color = colorScheme.surfaceContainerHigh,
                                contentColor = colorScheme.onSurfaceVariant
                            ) {
                                Text(
                                    text = "${explorerEntries.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonospaceFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))

                    when {
                        isExplorerLoading && explorerEntries.isEmpty() -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(28.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                LoadingMorphIndicator(
                                    size = 28.dp,
                                    contentDescription = "Loading folder contents"
                                )
                            }
                        }

                        explorerEntries.isEmpty() -> {
                            Text(
                                text = "This folder is empty. Tap New File above to create one.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }

                        else -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                displayEntries.forEach { entry ->
                                    key(entry.path) {
                                        WelcomeBrowserRow(
                                            entry = entry,
                                            reducedMotion = reducedMotion,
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
                                            }
                                        )
                                    }
                                }
                            }
                            if (explorerEntries.size > WELCOME_ENTRIES_LIMIT) {
                                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    TextButton(
                                        onClick = onBrowseExplorer,
                                        shape = CircleShape
                                    ) {
                                        Text("View all in Explorer (${explorerEntries.size})")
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
private fun WelcomeBrowserRow(
    entry: WorkspaceFileItem,
    reducedMotion: Boolean,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.985f else 1f,
        animationSpec = AgyMotion.buttonSquish(),
        label = "welcomeRowScale"
    )

    val ext = entry.extension.ifBlank { entry.name.substringAfterLast('.', "") }
    val (entryIcon, entryTint) = if (entry.isDirectory) {
        Icons.Rounded.Folder to colorScheme.primary
    } else {
        semanticFileIconAndTint(ext)
    }

    Surface(
        onClick = onClick,
        interactionSource = interactionSource,
        shape = WELCOME_ROW_SHAPE,
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = WELCOME_ICON_SEAT_SHAPE,
                color = colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = entryIcon,
                        contentDescription = null,
                        tint = entryTint,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Text(
                text = entry.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (entry.isDirectory) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (entry.isDirectory) {
                Surface(
                    shape = TYPE_BADGE_SHAPE,
                    color = colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    contentColor = colorScheme.onSecondaryContainer
                ) {
                    Text(
                        text = if (entry.childCount != null) "${entry.childCount} items" else "DIR",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonospaceFontFamily,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            } else {
                if (ext.isNotBlank()) {
                    Surface(
                        shape = TYPE_BADGE_SHAPE,
                        color = colorScheme.surfaceContainerHigh,
                        contentColor = colorScheme.onSurfaceVariant
                    ) {
                        Text(
                            text = ext.uppercase(Locale.ROOT),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonospaceFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = formatBytes(entry.sizeBytes),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = MonospaceFontFamily,
                    color = colorScheme.onSurfaceVariant
                )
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
                        shape = PROJECT_ITEM_SHAPE,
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
                                imageVector = Icons.Rounded.PlayArrow,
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
    icon: ImageVector,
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
        trimmed == "." || trimmed == ".." || trimmed == ".git" -> "Invalid name"
        trimmed.contains('/') || trimmed.contains('\\') || trimmed.contains('\u0000') ->
            "Name cannot contain path separators"
        else -> null
    }
    val canSubmit = trimmed.isNotEmpty() && error == null

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = DIALOG_SHAPE,
        icon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text(label) },
                placeholder = { Text(placeholder) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (canSubmit) onConfirm(trimmed)
                    }
                ),
                isError = error != null,
                supportingText = error?.let { msg -> { Text(msg) } },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(trimmed) },
                enabled = canSubmit,
                shape = CircleShape
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = CircleShape
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun RenameEntryDialog(
    entry: WorkspaceFileItem,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var input by rememberSaveable(entry.path) { mutableStateOf(entry.name) }
    val trimmed = input.trim()
    val error = when {
        trimmed.isEmpty() -> null
        trimmed == "." || trimmed == ".." || trimmed == ".git" -> "Invalid name"
        trimmed.contains('/') || trimmed.contains('\\') || trimmed.contains('\u0000') ->
            "Name cannot contain path separators"
        else -> null
    }
    val canSubmit = trimmed.isNotEmpty() && trimmed != entry.name && error == null

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = DIALOG_SHAPE,
        icon = {
            Icon(
                imageVector = Icons.Rounded.DriveFileRenameOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("Rename ${if (entry.isDirectory) "Folder" else "File"}") },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("New name") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (canSubmit) onConfirm(trimmed)
                    }
                ),
                isError = error != null,
                supportingText = error?.let { msg -> { Text(msg) } },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(trimmed) },
                enabled = canSubmit,
                shape = CircleShape
            ) {
                Text("Rename")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = CircleShape
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun GoToLineDialog(
    totalLines: Int,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var input by rememberSaveable { mutableStateOf("") }
    val parsedLine = input.trim().toIntOrNull()
    val error = when {
        input.isBlank() -> null
        parsedLine == null -> "Enter a valid line number"
        parsedLine < 1 || parsedLine > totalLines -> "Enter a line between 1 and $totalLines"
        else -> null
    }
    val canSubmit = parsedLine != null && parsedLine in 1..totalLines

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = DIALOG_SHAPE,
        icon = {
            Icon(
                imageVector = Icons.Rounded.FormatListNumbered,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("Go to Line") },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { next ->
                    if (next.length <= 9 && next.all { it.isDigit() }) {
                        input = next
                    }
                },
                label = { Text("Line 1..$totalLines") },
                placeholder = { Text("1") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        if (canSubmit) parsedLine?.let(onConfirm)
                    }
                ),
                isError = error != null,
                supportingText = error?.let { msg -> { Text(msg) } },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { parsedLine?.let(onConfirm) },
                enabled = canSubmit,
                shape = CircleShape
            ) {
                Text("Jump")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = CircleShape
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun PendingCloseTabDialog(
    dirtyTab: EditorTab,
    onDiscard: () -> Unit,
    onSaveAndClose: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = DIALOG_SHAPE,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Save,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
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
                    onClick = onDiscard,
                    shape = CircleShape,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("Discard")
                }
                Button(
                    onClick = onSaveAndClose,
                    shape = CircleShape
                ) {
                    Text("Save")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = CircleShape
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun PendingCloseMultipleTabsDialog(
    dirtyCount: Int,
    isCloseAll: Boolean,
    onDiscard: () -> Unit,
    onSaveAndClose: () -> Unit,
    onDismiss: () -> Unit
) {
    val label = if (isCloseAll) "Close all tabs?" else "Close other tabs?"
    val filePhrase = if (dirtyCount == 1) "1 file has" else "$dirtyCount files have"
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = DIALOG_SHAPE,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Save,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text(label) },
        text = {
            Text(
                text = "$filePhrase unsaved edits. Save before closing?",
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = onDiscard,
                    shape = CircleShape,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("Discard")
                }
                Button(
                    onClick = onSaveAndClose,
                    shape = CircleShape
                ) {
                    Text("Save All")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = CircleShape
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun PendingDeleteEntryDialog(
    entry: WorkspaceFileItem,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = DIALOG_SHAPE,
        icon = {
            Icon(
                imageVector = Icons.Rounded.DeleteForever,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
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
                onClick = onConfirm,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = CircleShape
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun NoWebProjectDialog(
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = DIALOG_SHAPE,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Public,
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
            FilledTonalButton(
                onClick = onDismiss,
                shape = CircleShape
            ) {
                Text("OK")
            }
        }
    )
}

private fun isServerRunningForProject(
    summary: WebPreviewSummary,
    project: DetectedWebProject
): Boolean {
    if (summary.status != WebServerStatus.RUNNING) return false
    val runningWs = summary.workspacePath ?: return false
    val targetRoot = project.projectRootPath.ifBlank { return false }
    if (normalizePathQuick(runningWs) != normalizePathQuick(targetRoot)) return false
    val entry = project.entryFile
    if (entry != null && project.kind == WebProjectKind.STATIC) {
        return summary.url?.endsWith("/$entry") == true
    }
    return true
}
