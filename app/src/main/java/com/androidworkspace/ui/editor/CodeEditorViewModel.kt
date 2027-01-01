package com.androidworkspace.ui.editor

import android.app.Application
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.androidworkspace.model.FileContentResult
import com.androidworkspace.model.WorkspaceFileItem
import com.androidworkspace.model.WorkspaceFolder
import com.androidworkspace.service.AppSettings
import com.androidworkspace.service.CodeSymbol
import com.androidworkspace.service.DetectedWebProject
import com.androidworkspace.service.WebDevServerManager
import com.androidworkspace.service.WebDevServerState
import com.androidworkspace.service.WebProjectKind
import com.androidworkspace.service.WebServerStatus
import com.androidworkspace.service.WorkspaceManager
import com.androidworkspace.ui.workspaces.CodeEditorHistory
import com.androidworkspace.ui.workspaces.CodeEditorTextOps
import java.io.File
import java.nio.file.Files
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class WebPreviewSummary(
    val status: WebServerStatus = WebServerStatus.IDLE,
    val workspacePath: String? = null,
    val url: String? = null,
    val port: Int = 8080
)

data class EditorTab(
    val id: String, // canonical file path
    val workspacePath: String,
    val fileItem: WorkspaceFileItem,
    val savedContent: String,
    val value: TextFieldValue,
    val history: CodeEditorHistory,
    val historyRevision: Int = 0,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val justSaved: Boolean = false,
    val isBinary: Boolean = false,
    val isTruncated: Boolean = false,
    val error: String? = null,
    val wordWrap: Boolean = true,
    val findQuery: String = "",
    val activeFindMatchIndex: Int = 0,
    val findMatchCase: Boolean = false,
    val findWholeWord: Boolean = false,
    val findUseRegex: Boolean = false,
    val lastKnownModifiedMs: Long = 0L,
    val canUndoSnapshot: Boolean = false,
    val canRedoSnapshot: Boolean = false
) {
    val isDirty: Boolean
        get() = !isBinary && !isTruncated && error == null && value.text != savedContent

    val canUndo: Boolean
        get() = history.canUndo

    val canRedo: Boolean
        get() = history.canRedo
}

class CodeEditorViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val TAG = "CodeEditorViewModel"
        private const val JUST_SAVED_RESET_MS = 2000L
        private const val DEFAULT_STATIC_PORT = 8080
        private const val MIN_EDITOR_FONT_SIZE_SP = 10f
        private const val MAX_EDITOR_FONT_SIZE_SP = 22f
    }

    private val workspaceManager = WorkspaceManager(application)
    private val appSettings = AppSettings.getInstance(application)
    private val webDevServerManager = WebDevServerManager.getInstance(application)
    val perfLogger: EditorPerfLogger = EditorPerfLogger.getInstance(application)

    private val _availableWorkspaces = MutableStateFlow<List<WorkspaceFolder>>(emptyList())
    val availableWorkspaces: StateFlow<List<WorkspaceFolder>> = _availableWorkspaces.asStateFlow()

    private val _selectedWorkspace = MutableStateFlow<WorkspaceFolder?>(null)
    val selectedWorkspace: StateFlow<WorkspaceFolder?> = _selectedWorkspace.asStateFlow()

    private val _explorerSubpath = MutableStateFlow("")
    val explorerSubpath: StateFlow<String> = _explorerSubpath.asStateFlow()

    private val _explorerEntries = MutableStateFlow<List<WorkspaceFileItem>>(emptyList())
    val explorerEntries: StateFlow<List<WorkspaceFileItem>> = _explorerEntries.asStateFlow()

    private val _isExplorerLoading = MutableStateFlow(false)
    val isExplorerLoading: StateFlow<Boolean> = _isExplorerLoading.asStateFlow()

    private val _openTabs = MutableStateFlow<List<EditorTab>>(emptyList())
    val openTabs: StateFlow<List<EditorTab>> = _openTabs.asStateFlow()

    private val _activeTabId = MutableStateFlow<String?>(null)
    val activeTabId: StateFlow<String?> = _activeTabId.asStateFlow()

    private val tabBuffers = HashMap<String, TextFieldValue>()
    private val _activeEditorValue = MutableStateFlow(TextFieldValue())
    val activeEditorValue: StateFlow<TextFieldValue> = _activeEditorValue.asStateFlow()

    val showHiddenFiles: StateFlow<Boolean> = appSettings.workspaceShowHiddenFiles
    val editorAutoIndent: StateFlow<Boolean> = appSettings.editorAutoIndent
    val editorAutoPair: StateFlow<Boolean> = appSettings.editorAutoPair

    private val _editorFontSizeSp = MutableStateFlow(appSettings.editorFontSizeSp.value)
    val editorFontSizeSp: StateFlow<Float> = _editorFontSizeSp.asStateFlow()

    private val _outlineSymbols = MutableStateFlow<List<CodeSymbol>>(emptyList())
    val outlineSymbols: StateFlow<List<CodeSymbol>> = _outlineSymbols.asStateFlow()

    private val _isOutlineLoading = MutableStateFlow(false)
    val isOutlineLoading: StateFlow<Boolean> = _isOutlineLoading.asStateFlow()

    private val _externalChangeTabId = MutableStateFlow<String?>(null)
    val externalChangeTabId: StateFlow<String?> = _externalChangeTabId.asStateFlow()

    private val _detectedProjects = MutableStateFlow<List<DetectedWebProject>>(emptyList())
    val detectedProjects: StateFlow<List<DetectedWebProject>> = _detectedProjects.asStateFlow()

    val webDevServerState: StateFlow<WebDevServerState> = webDevServerManager.state

    val webPreviewSummary: StateFlow<WebPreviewSummary> = webDevServerManager.state
        .map { state ->
            WebPreviewSummary(
                status = state.status,
                workspacePath = state.workspacePath,
                url = state.url,
                port = state.port
            )
        }
        .distinctUntilChanged()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = webDevServerManager.state.value.let { state ->
                WebPreviewSummary(
                    status = state.status,
                    workspacePath = state.workspacePath,
                    url = state.url,
                    port = state.port
                )
            }
        )

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private var workspacesJob: Job? = null
    private var explorerJob: Job? = null
    private var projectsScanJob: Job? = null
    private var outlineJob: Job? = null
    private var externalCheckJob: Job? = null
    private val tabLoadJobs = mutableMapOf<String, Job>()
    private val justSavedJobs = mutableMapOf<String, Job>()

    init {
        refreshWorkspaces()
    }

    fun refreshWorkspaces() {
        workspacesJob?.cancel()
        workspacesJob = viewModelScope.launch {
            try {
                val list = workspaceManager.listWorkspaces()
                _availableWorkspaces.value = list

                val currentWs = _selectedWorkspace.value
                val preferredPath = currentWs?.path ?: appSettings.activeWorkspace.value
                val matched = findMatchingWorkspace(list, preferredPath) ?: list.firstOrNull()

                val changedWorkspace = currentWs == null ||
                    matched == null ||
                    !sameNormalizedPath(currentWs.path, matched.path)

                _selectedWorkspace.value = matched
                if (matched == null) {
                    _explorerSubpath.value = ""
                    _explorerEntries.value = emptyList()
                    _detectedProjects.value = emptyList()
                } else {
                    if (changedWorkspace) {
                        _explorerSubpath.value = ""
                    }
                    loadExplorerEntries()
                    refreshDetectedProjects()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error refreshing workspaces: ${e.message}", e)
                _statusMessage.value = e.message ?: "Failed to load workspaces"
            }
        }
    }

    fun selectWorkspace(workspace: WorkspaceFolder) {
        val current = _selectedWorkspace.value
        val changed = current == null || !sameNormalizedPath(current.path, workspace.path)
        _selectedWorkspace.value = workspace
        if (changed) {
            _explorerSubpath.value = ""
        }
        loadExplorerEntries()
        refreshDetectedProjects()
    }

    fun openWorkspaceAndFile(workspacePath: String, fileItem: WorkspaceFileItem? = null) {
        workspacesJob?.cancel()
        workspacesJob = viewModelScope.launch {
            try {
                val list = workspaceManager.listWorkspaces()
                _availableWorkspaces.value = list

                val matched = findMatchingWorkspace(list, workspacePath) ?: withContext(Dispatchers.IO) {
                    val canonPath = canonicalizePath(workspacePath)
                    list.firstOrNull { sameCanonicalPath(it.path, canonPath) } ?: run {
                        val dir = File(workspacePath)
                        if (dir.exists() && dir.isDirectory) {
                            val canon = runCatching { dir.canonicalFile }.getOrElse { dir }
                            WorkspaceFolder(
                                id = "ws_${canon.absolutePath.hashCode()}",
                                name = canon.name.ifBlank { "Workspace" },
                                path = canon.absolutePath,
                                isDefault = false,
                                isExternal = false,
                                exists = true
                            )
                        } else {
                            null
                        }
                    }
                }

                if (matched == null) {
                    _statusMessage.value = "Workspace folder not found: $workspacePath"
                    return@launch
                }

                _selectedWorkspace.value = matched

                if (fileItem != null) {
                    val targetSubpath = withContext(Dispatchers.IO) {
                        val dirPath = if (fileItem.isDirectory) {
                            fileItem.path
                        } else {
                            File(fileItem.path).parent ?: matched.path
                        }
                        val rel = computeRelativePath(matched.path, dirPath)
                        sanitizeSubpath(rel) ?: ""
                    }
                    _explorerSubpath.value = targetSubpath
                    loadExplorerEntries()
                    refreshDetectedProjects()
                    if (!fileItem.isDirectory) {
                        openFileInWorkspace(fileItem, matched.path)
                    }
                } else {
                    _explorerSubpath.value = ""
                    loadExplorerEntries()
                    refreshDetectedProjects()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error opening workspace and file: ${e.message}", e)
                _statusMessage.value = e.message ?: "Failed to open workspace"
            }
        }
    }

    fun navigateExplorer(subpath: String) {
        val clean = sanitizeSubpath(subpath) ?: return
        _explorerSubpath.value = clean
        loadExplorerEntries()
    }

    fun navigateExplorerUp() {
        val current = _explorerSubpath.value
        if (current.isEmpty()) return
        val parent = if (current.contains('/')) current.substringBeforeLast('/') else ""
        navigateExplorer(parent)
    }

    fun toggleShowHiddenFiles() {
        appSettings.setWorkspaceShowHiddenFiles(!appSettings.workspaceShowHiddenFiles.value)
        loadExplorerEntries()
    }

    fun adjustFontSize(deltaSp: Float) {
        val next = (_editorFontSizeSp.value + deltaSp).coerceIn(MIN_EDITOR_FONT_SIZE_SP, MAX_EDITOR_FONT_SIZE_SP)
        _editorFontSizeSp.value = next
        appSettings.setEditorFontSizeSp(next)
    }

    fun toggleEditorAutoIndent() {
        appSettings.setEditorAutoIndent(!appSettings.editorAutoIndent.value)
    }

    fun toggleEditorAutoPair() {
        appSettings.setEditorAutoPair(!appSettings.editorAutoPair.value)
    }

    fun openFile(fileItem: WorkspaceFileItem) {
        if (fileItem.isDirectory) return
        val wsPath = resolveWorkspacePathForFile(fileItem.path)
        openFileInWorkspace(fileItem, wsPath)
    }

    private fun openFileInWorkspace(fileItem: WorkspaceFileItem, workspacePath: String) {
        if (fileItem.isDirectory) return
        viewModelScope.launch {
            val openStartNs = System.nanoTime()
            val memBefore = EditorPerfLogger.captureMemSnapshot()
            val tabId = withContext(Dispatchers.IO) {
                val f = File(fileItem.path)
                val isSymlink = runCatching { Files.isSymbolicLink(f.toPath()) }.getOrDefault(false)
                if (isSymlink) {
                    f.absolutePath
                } else {
                    runCatching { f.canonicalPath }.getOrElse { f.absolutePath }
                }
            }
            val canonMs = (System.nanoTime() - openStartNs) / 1_000_000.0

            val existing = _openTabs.value.firstOrNull { it.id == tabId }
            if (existing != null) {
                val prevId = _activeTabId.value
                if (prevId != existing.id) {
                    val prevName = _openTabs.value.firstOrNull { it.id == prevId }?.fileItem?.name
                    val flushStartNs = System.nanoTime()
                    flushTabBuffer(prevId)
                    val flushMs = (System.nanoTime() - flushStartNs) / 1_000_000.0
                    _activeTabId.value = existing.id
                    val buf = tabBuffers[existing.id] ?: existing.value
                    _activeEditorValue.value = buf
                    val lines = countLinesFast(buf.text)
                    perfLogger.updateActiveContext(
                        fileName = existing.fileItem.name,
                        chars = buf.text.length,
                        lines = lines,
                        wordWrap = existing.wordWrap,
                        tabsCount = _openTabs.value.size
                    )
                    perfLogger.markTabSwitchStart(
                        fromFile = prevName,
                        toFile = existing.fileItem.name,
                        flushMs = flushMs,
                        chars = buf.text.length,
                        lines = lines,
                        tabsCount = _openTabs.value.size,
                        totalBufferedChars = totalBufferedCharsCount()
                    )
                }
                return@launch
            }

            val resolvedWsPath = if (workspacePath.isNotBlank()) {
                workspacePath
            } else {
                resolveWorkspacePathForFile(tabId)
            }
            val initialTab = EditorTab(
                id = tabId,
                workspacePath = resolvedWsPath,
                fileItem = fileItem.copy(path = tabId),
                savedContent = "",
                value = TextFieldValue(""),
                history = CodeEditorHistory(""),
                isLoading = true,
                wordWrap = appSettings.codePreviewWordWrap.value
            )

            flushTabBuffer(_activeTabId.value)
            tabBuffers[tabId] = initialTab.value
            _openTabs.update { tabs ->
                if (tabs.any { it.id == tabId }) tabs else tabs + initialTab
            }
            _activeTabId.value = tabId
            _activeEditorValue.value = initialTab.value
            perfLogger.updateActiveContext(
                fileName = initialTab.fileItem.name,
                chars = 0,
                lines = 1,
                wordWrap = initialTab.wordWrap,
                tabsCount = _openTabs.value.size
            )

            launchTabLoad(
                tabId = tabId,
                workspacePath = resolvedWsPath,
                openStartNs = openStartNs,
                canonMs = canonMs,
                memBefore = memBefore
            )
        }
    }

    fun reloadTab(tabId: String) {
        val tab = _openTabs.value.firstOrNull { it.id == tabId } ?: return
        justSavedJobs.remove(tabId)?.cancel()
        updateTabById(tabId) { current ->
            current.copy(
                isLoading = true,
                isSaving = false,
                justSaved = false,
                error = null
            )
        }
        launchTabLoad(tabId = tabId, workspacePath = tab.workspacePath)
    }

    private fun launchTabLoad(
        tabId: String,
        workspacePath: String,
        openStartNs: Long = System.nanoTime(),
        canonMs: Double = 0.0,
        memBefore: EditorPerfLogger.RuntimeMemSnapshot = EditorPerfLogger.captureMemSnapshot()
    ) {
        tabLoadJobs.remove(tabId)?.cancel()
        val loadJob = viewModelScope.launch {
            try {
                val ioStartNs = System.nanoTime()
                val result = workspaceManager.readFileContentStructured(
                    filePath = tabId,
                    workspacePath = workspacePath
                )
                val diskModifiedMs = withContext(Dispatchers.IO) {
                    runCatching { File(tabId).lastModified() }.getOrDefault(0L)
                }
                val ioMs = (System.nanoTime() - ioStartNs) / 1_000_000.0
                ensureActive()
                val applyStartNs = System.nanoTime()
                applyReadResultToTab(tabId, result, diskModifiedMs)
                val applyMs = (System.nanoTime() - applyStartNs) / 1_000_000.0
                val totalMs = (System.nanoTime() - openStartNs) / 1_000_000.0
                val tab = _openTabs.value.firstOrNull { it.id == tabId }
                val fileName = tab?.fileItem?.name ?: File(tabId).name
                val ext = tab?.fileItem?.extension?.ifBlank { fileName.substringAfterLast('.', "") } ?: ""
                val lines = countLinesFast(result.content)
                if (_activeTabId.value == tabId) {
                    perfLogger.updateActiveContext(
                        fileName = fileName,
                        chars = result.content.length,
                        lines = lines,
                        wordWrap = tab?.wordWrap ?: true,
                        tabsCount = _openTabs.value.size
                    )
                    perfLogger.markTabSwitchStart(
                        fromFile = "<opening>",
                        toFile = fileName,
                        flushMs = 0.0,
                        chars = result.content.length,
                        lines = lines,
                        tabsCount = _openTabs.value.size,
                        totalBufferedChars = totalBufferedCharsCount()
                    )
                }
                perfLogger.logFileOpen(
                    fileName = fileName,
                    ext = ext,
                    bytes = result.totalBytes,
                    chars = result.content.length,
                    lines = lines,
                    canonMs = canonMs,
                    ioMs = ioMs,
                    applyMs = applyMs,
                    totalMs = totalMs,
                    isBinary = result.isBinary,
                    isTruncated = result.isTruncated,
                    tabsCount = _openTabs.value.size,
                    totalBufferedChars = totalBufferedCharsCount(),
                    memBefore = memBefore,
                    memAfter = EditorPerfLogger.captureMemSnapshot()
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error loading file $tabId: ${e.message}", e)
                perfLogger.logUiEvent("FILE_OPEN_ERROR", "file=$tabId err=${e.message}", com.androidworkspace.service.LogLevel.ERROR)
                updateTabById(tabId) { tab ->
                    tab.copy(
                        isLoading = false,
                        error = e.message ?: "Failed to read file"
                    )
                }
            } finally {
                if (tabLoadJobs[tabId] === coroutineContext[Job]) {
                    tabLoadJobs.remove(tabId)
                }
            }
        }
        tabLoadJobs[tabId] = loadJob
    }

    private fun applyReadResultToTab(
        tabId: String,
        result: FileContentResult,
        diskModifiedMs: Long = 0L
    ) {
        val loadedValue = when {
            result.error != null || result.isBinary -> TextFieldValue()
            else -> TextFieldValue(result.content, TextRange(0))
        }
        tabBuffers[tabId] = loadedValue
        if (_activeTabId.value == tabId) {
            _activeEditorValue.value = loadedValue
        }
        if (_externalChangeTabId.value == tabId) {
            _externalChangeTabId.value = null
        }

        updateTabById(tabId) { tab ->
            val updatedFileItem = if (diskModifiedMs > 0L) {
                tab.fileItem.copy(lastModified = diskModifiedMs)
            } else {
                tab.fileItem
            }
            when {
                result.error != null -> tab.copy(
                    isLoading = false,
                    isBinary = false,
                    isTruncated = false,
                    error = result.error
                )
                result.isBinary -> tab.copy(
                    fileItem = updatedFileItem,
                    isLoading = false,
                    isBinary = true,
                    isTruncated = false,
                    error = null,
                    savedContent = "",
                    value = loadedValue,
                    history = CodeEditorHistory(""),
                    lastKnownModifiedMs = diskModifiedMs,
                    canUndoSnapshot = false,
                    canRedoSnapshot = false
                )
                result.isTruncated -> tab.copy(
                    fileItem = updatedFileItem,
                    isLoading = false,
                    isBinary = false,
                    isTruncated = true,
                    error = null,
                    savedContent = result.content,
                    value = loadedValue,
                    history = CodeEditorHistory(result.content, initialSelection = TextRange(0)),
                    lastKnownModifiedMs = diskModifiedMs,
                    canUndoSnapshot = false,
                    canRedoSnapshot = false
                )
                else -> tab.copy(
                    fileItem = updatedFileItem,
                    isLoading = false,
                    isBinary = false,
                    isTruncated = false,
                    error = null,
                    savedContent = result.content,
                    value = loadedValue,
                    history = CodeEditorHistory(
                        initialText = result.content,
                        initialSelection = TextRange(0)
                    ),
                    historyRevision = tab.historyRevision + 1,
                    lastKnownModifiedMs = diskModifiedMs,
                    canUndoSnapshot = false,
                    canRedoSnapshot = false
                )
            }
        }
    }

    fun selectTab(tabId: String) {
        val targetTab = _openTabs.value.firstOrNull { it.id == tabId } ?: return
        val prevId = _activeTabId.value
        val prevName = _openTabs.value.firstOrNull { it.id == prevId }?.fileItem?.name
        val flushStartNs = System.nanoTime()
        if (prevId != tabId) {
            flushTabBuffer(prevId)
            _activeTabId.value = tabId
            outlineJob?.cancel()
            _outlineSymbols.value = emptyList()
            _isOutlineLoading.value = false
            if (_externalChangeTabId.value != tabId) {
                _externalChangeTabId.value = null
            }
        }
        val flushMs = (System.nanoTime() - flushStartNs) / 1_000_000.0
        val buf = tabBuffers[tabId] ?: targetTab.value
        _activeEditorValue.value = buf
        val lines = countLinesFast(buf.text)
        perfLogger.updateActiveContext(
            fileName = targetTab.fileItem.name,
            chars = buf.text.length,
            lines = lines,
            wordWrap = targetTab.wordWrap,
            tabsCount = _openTabs.value.size
        )
        if (prevId != tabId) {
            perfLogger.markTabSwitchStart(
                fromFile = prevName,
                toFile = targetTab.fileItem.name,
                flushMs = flushMs,
                chars = buf.text.length,
                lines = lines,
                tabsCount = _openTabs.value.size,
                totalBufferedChars = totalBufferedCharsCount()
            )
        }
    }

    fun clearActiveTab() {
        flushTabBuffer(_activeTabId.value)
        _activeTabId.value = null
        _activeEditorValue.value = TextFieldValue()
        outlineJob?.cancel()
        _outlineSymbols.value = emptyList()
        _isOutlineLoading.value = false
        _externalChangeTabId.value = null
        perfLogger.updateActiveContext(null, 0, 0, true, _openTabs.value.size)
    }

    fun closeTab(tabId: String) {
        val closingName = _openTabs.value.firstOrNull { it.id == tabId }?.fileItem?.name
        tabLoadJobs.remove(tabId)?.cancel()
        justSavedJobs.remove(tabId)?.cancel()
        tabBuffers.remove(tabId)
        if (_externalChangeTabId.value == tabId) {
            _externalChangeTabId.value = null
        }

        val currentTabs = _openTabs.value
        val index = currentTabs.indexOfFirst { it.id == tabId }
        if (index < 0) return

        val remaining = currentTabs.filterNot { it.id == tabId }
        _openTabs.value = remaining
        if (_activeTabId.value == tabId) {
            val nextTab = if (remaining.isEmpty()) {
                null
            } else {
                remaining[index.coerceAtMost(remaining.lastIndex)]
            }
            _activeTabId.value = nextTab?.id
            val nextBuf = nextTab?.let { tabBuffers[it.id] ?: it.value } ?: TextFieldValue()
            _activeEditorValue.value = nextBuf
            outlineJob?.cancel()
            _outlineSymbols.value = emptyList()
            _isOutlineLoading.value = false
            perfLogger.updateActiveContext(
                fileName = nextTab?.fileItem?.name,
                chars = nextBuf.text.length,
                lines = countLinesFast(nextBuf.text),
                wordWrap = nextTab?.wordWrap ?: true,
                tabsCount = remaining.size
            )
        } else {
            perfLogger.openTabsCount = remaining.size
        }
        perfLogger.logUiEvent("TAB_CLOSE", "closed=${closingName ?: tabId} remainingTabs=${remaining.size}")
    }

    fun closeOtherTabs(keepTabId: String) {
        val currentTabs = _openTabs.value
        val kept = currentTabs.firstOrNull { it.id == keepTabId } ?: return
        for (tab in currentTabs) {
            if (tab.id != keepTabId) {
                tabLoadJobs.remove(tab.id)?.cancel()
                justSavedJobs.remove(tab.id)?.cancel()
                tabBuffers.remove(tab.id)
            }
        }
        _openTabs.value = listOf(kept)
        if (_externalChangeTabId.value != null && _externalChangeTabId.value != keepTabId) {
            _externalChangeTabId.value = null
        }
        if (_activeTabId.value != keepTabId) {
            _activeTabId.value = keepTabId
            _activeEditorValue.value = tabBuffers[keepTabId] ?: kept.value
            outlineJob?.cancel()
            _outlineSymbols.value = emptyList()
            _isOutlineLoading.value = false
        }
    }

    fun closeAllTabs() {
        val currentTabs = _openTabs.value
        for (tab in currentTabs) {
            tabLoadJobs.remove(tab.id)?.cancel()
            justSavedJobs.remove(tab.id)?.cancel()
            tabBuffers.remove(tab.id)
        }
        _openTabs.value = emptyList()
        _activeTabId.value = null
        _activeEditorValue.value = TextFieldValue()
        outlineJob?.cancel()
        _outlineSymbols.value = emptyList()
        _isOutlineLoading.value = false
        _externalChangeTabId.value = null
    }

    fun closeSavedTabs() {
        val currentTabs = _openTabs.value
        if (currentTabs.isEmpty()) return
        val activeId = _activeTabId.value
        val remaining = mutableListOf<EditorTab>()
        var closedActiveIndex = -1

        currentTabs.forEachIndexed { index, tab ->
            val latestText = (tabBuffers[tab.id] ?: tab.value).text
            val isTabDirty = !tab.isBinary && !tab.isTruncated && tab.error == null && latestText != tab.savedContent
            if (isTabDirty || tab.isSaving) {
                remaining.add(tab)
            } else {
                if (tab.id == activeId) {
                    closedActiveIndex = index
                }
                tabLoadJobs.remove(tab.id)?.cancel()
                justSavedJobs.remove(tab.id)?.cancel()
                tabBuffers.remove(tab.id)
            }
        }

        if (remaining.size == currentTabs.size) return
        _openTabs.value = remaining
        val extTabId = _externalChangeTabId.value
        if (extTabId != null && remaining.none { it.id == extTabId }) {
            _externalChangeTabId.value = null
        }
        if (activeId != null && remaining.none { it.id == activeId }) {
            val nextTab = if (remaining.isEmpty()) {
                null
            } else {
                remaining[closedActiveIndex.coerceIn(0, remaining.lastIndex)]
            }
            _activeTabId.value = nextTab?.id
            _activeEditorValue.value = nextTab?.let { tabBuffers[it.id] ?: it.value } ?: TextFieldValue()
            outlineJob?.cancel()
            _outlineSymbols.value = emptyList()
            _isOutlineLoading.value = false
        }
    }

    fun updateActiveTabValue(newValue: TextFieldValue) {
        val tab = activeTab() ?: return
        if (tab.isLoading || tab.isBinary || tab.isTruncated || tab.error != null) return

        val editStartNs = System.nanoTime()
        val prevBuffer = tabBuffers[tab.id] ?: tab.value
        val textChanged = newValue.text != prevBuffer.text
        tabBuffers[tab.id] = newValue
        _activeEditorValue.value = newValue

        val histStartNs = System.nanoTime()
        tab.history.record(newValue)
        val histMs = (System.nanoTime() - histStartNs) / 1_000_000.0
        if (textChanged) {
            justSavedJobs.remove(tab.id)?.cancel()
        }

        val newDirty = newValue.text != tab.savedContent
        val newCanUndo = tab.history.canUndo
        val newCanRedo = tab.history.canRedo

        var emitMs = 0.0
        if (tab.isDirty != newDirty ||
            newCanUndo != tab.canUndoSnapshot ||
            newCanRedo != tab.canRedoSnapshot ||
            (textChanged && tab.justSaved)
        ) {
            val emitStartNs = System.nanoTime()
            updateTabById(tab.id) { current ->
                current.copy(
                    value = newValue,
                    justSaved = if (textChanged) false else current.justSaved,
                    historyRevision = if (textChanged) current.historyRevision + 1 else current.historyRevision,
                    canUndoSnapshot = newCanUndo,
                    canRedoSnapshot = newCanRedo
                )
            }
            emitMs = (System.nanoTime() - emitStartNs) / 1_000_000.0
        }
        val totalEditMs = (System.nanoTime() - editStartNs) / 1_000_000.0
        if (textChanged) {
            perfLogger.activeFileChars = newValue.text.length
        }
        perfLogger.recordInputEdit(
            fileName = tab.fileItem.name,
            chars = newValue.text.length,
            textChanged = textChanged,
            historyMs = histMs,
            emitMs = emitMs,
            totalEditMs = totalEditMs
        )
    }

    fun undoActiveTab() {
        val tab = activeTab() ?: return
        if (tab.isLoading || tab.isBinary || tab.isTruncated || tab.error != null) return
        val currentValue = tabBuffers[tab.id] ?: tab.value
        val restored = tab.history.undo(currentValue) ?: return
        justSavedJobs.remove(tab.id)?.cancel()
        tabBuffers[tab.id] = restored
        _activeEditorValue.value = restored
        updateTabById(tab.id) { current ->
            current.copy(
                value = restored,
                justSaved = false,
                historyRevision = current.historyRevision + 1,
                canUndoSnapshot = current.history.canUndo,
                canRedoSnapshot = current.history.canRedo
            )
        }
    }

    fun redoActiveTab() {
        val tab = activeTab() ?: return
        if (tab.isLoading || tab.isBinary || tab.isTruncated || tab.error != null) return
        val currentValue = tabBuffers[tab.id] ?: tab.value
        val restored = tab.history.redo(currentValue) ?: return
        justSavedJobs.remove(tab.id)?.cancel()
        tabBuffers[tab.id] = restored
        _activeEditorValue.value = restored
        updateTabById(tab.id) { current ->
            current.copy(
                value = restored,
                justSaved = false,
                historyRevision = current.historyRevision + 1,
                canUndoSnapshot = current.history.canUndo,
                canRedoSnapshot = current.history.canRedo
            )
        }
    }

    fun goToLineInActiveTab(oneBasedLine: Int) {
        val tab = activeTab() ?: return
        if (tab.isLoading || tab.isBinary || tab.error != null) return
        val currentValue = tabBuffers[tab.id] ?: tab.value
        val offset = CodeEditorTextOps.offsetForLine(currentValue.text, oneBasedLine)
        val updated = currentValue.copy(selection = TextRange(offset), composition = null)
        tabBuffers[tab.id] = updated
        _activeEditorValue.value = updated
        tab.history.record(updated)
    }

    fun replaceNextMatchInActiveTab(query: String, replacement: String) {
        val tab = activeTab() ?: return
        if (tab.isLoading || tab.isBinary || tab.isTruncated || tab.error != null) return
        if (query.isEmpty()) return

        val currentValue = tabBuffers[tab.id] ?: tab.value
        val matches = CodeEditorTextOps.findMatchRanges(
            text = currentValue.text,
            query = query,
            matchCase = tab.findMatchCase,
            wholeWord = tab.findWholeWord,
            useRegex = tab.findUseRegex
        )
        if (matches.isEmpty()) return

        val queryMatches = if (tab.findMatchCase) {
            tab.findQuery == query
        } else {
            tab.findQuery.equals(query, ignoreCase = true)
        }
        val targetIdx = if (queryMatches && tab.activeFindMatchIndex in matches.indices) {
            tab.activeFindMatchIndex
        } else {
            val cursor = minOf(currentValue.selection.start, currentValue.selection.end)
            val afterCursor = matches.indexOfFirst { it.first >= cursor }
            if (afterCursor >= 0) afterCursor else 0
        }
        val range = matches[targetIdx]
        val updated = CodeEditorTextOps.replaceRange(currentValue, range, replacement)
        tab.history.record(updated, forceSnapshot = true)
        justSavedJobs.remove(tab.id)?.cancel()
        tabBuffers[tab.id] = updated
        _activeEditorValue.value = updated

        val remainingCount = CodeEditorTextOps.findMatchRanges(
            text = updated.text,
            query = query,
            matchCase = tab.findMatchCase,
            wholeWord = tab.findWholeWord,
            useRegex = tab.findUseRegex
        ).size
        val nextMatchIndex = if (remainingCount <= 0) 0 else targetIdx.coerceAtMost(remainingCount - 1)

        updateTabById(tab.id) { current ->
            current.copy(
                value = updated,
                justSaved = false,
                historyRevision = current.historyRevision + 1,
                canUndoSnapshot = current.history.canUndo,
                canRedoSnapshot = current.history.canRedo,
                activeFindMatchIndex = nextMatchIndex
            )
        }
    }

    fun replaceAllMatchesInActiveTab(query: String, replacement: String) {
        val tab = activeTab() ?: return
        if (tab.isLoading || tab.isBinary || tab.isTruncated || tab.error != null) return
        if (query.isEmpty()) return

        val currentValue = tabBuffers[tab.id] ?: tab.value
        val (updated, count) = CodeEditorTextOps.replaceAllOccurrences(
            value = currentValue,
            query = query,
            replacement = replacement,
            matchCase = tab.findMatchCase,
            wholeWord = tab.findWholeWord,
            useRegex = tab.findUseRegex
        )
        if (count <= 0 || updated.text == currentValue.text) return
        tab.history.record(updated, forceSnapshot = true)
        justSavedJobs.remove(tab.id)?.cancel()
        tabBuffers[tab.id] = updated
        _activeEditorValue.value = updated

        updateTabById(tab.id) { current ->
            current.copy(
                value = updated,
                justSaved = false,
                historyRevision = current.historyRevision + 1,
                canUndoSnapshot = current.history.canUndo,
                canRedoSnapshot = current.history.canRedo,
                activeFindMatchIndex = 0
            )
        }
    }

    fun saveActiveTab(onResult: (Result<Unit>) -> Unit = {}) {
        val tab = activeTab()
        if (tab == null) {
            onResult(Result.failure(IllegalStateException("No active tab")))
            return
        }
        saveTabById(tab.id, onResult)
    }

    fun saveTabById(tabId: String, onResult: (Result<Unit>) -> Unit = {}) {
        val tab = _openTabs.value.firstOrNull { it.id == tabId }
        if (tab == null) {
            onResult(Result.failure(IllegalStateException("Tab not found")))
            return
        }
        if (tab.isLoading || tab.isSaving) {
            onResult(Result.failure(IllegalStateException("File is busy")))
            return
        }
        if (tab.isBinary || tab.isTruncated || tab.error != null) {
            onResult(Result.failure(IllegalStateException("File cannot be edited or saved")))
            return
        }

        val latestValue = tabBuffers[tabId] ?: tab.value
        val workspacePath = tab.workspacePath
        val contentToSave = latestValue.text

        justSavedJobs.remove(tabId)?.cancel()
        updateTabById(tabId) { current ->
            current.copy(
                value = latestValue,
                isSaving = true,
                justSaved = false,
                canUndoSnapshot = current.history.canUndo,
                canRedoSnapshot = current.history.canRedo
            )
        }

        viewModelScope.launch {
            val saveStartNs = System.nanoTime()
            val relPath = withContext(Dispatchers.IO) {
                computeRelativePath(workspacePath, tabId)
            }
            val ioStartNs = System.nanoTime()
            val saveRes = workspaceManager.saveFileContent(
                workspacePath = workspacePath,
                relativePath = relPath,
                content = contentToSave
            )
            val ioMs = (System.nanoTime() - ioStartNs) / 1_000_000.0
            saveRes.fold(
                onSuccess = { updatedItem ->
                    notifyWebServerRootsForFile(tabId, workspacePath)

                    updateTabById(tabId) { current ->
                        val bufferAfterSave = tabBuffers[tabId] ?: current.value
                        current.copy(
                            fileItem = updatedItem,
                            savedContent = contentToSave,
                            value = bufferAfterSave,
                            isSaving = false,
                            justSaved = bufferAfterSave.text == contentToSave,
                            lastKnownModifiedMs = updatedItem.lastModified,
                            canUndoSnapshot = current.history.canUndo,
                            canRedoSnapshot = current.history.canRedo
                        )
                    }
                    if (_externalChangeTabId.value == tabId) {
                        _externalChangeTabId.value = null
                    }

                    scheduleJustSavedReset(tabId)

                    val updatedInPlace = updateExplorerEntryInPlace(tabId, updatedItem)
                    if (!updatedInPlace) {
                        val ws = _selectedWorkspace.value
                        if (ws != null) {
                            val currentDirNorm = normalizePathString(currentExplorerDirPath(ws))
                            val parentNorm = normalizePathString(File(updatedItem.path).parent.orEmpty())
                            if (currentDirNorm == parentNorm &&
                                (appSettings.workspaceShowHiddenFiles.value || !updatedItem.name.startsWith("."))
                            ) {
                                loadExplorerEntries()
                            }
                        }
                    }

                    if (_detectedProjects.value.isEmpty() || isWebProjectRelevantFile(updatedItem.name)) {
                        refreshDetectedProjects()
                    }
                    val totalMs = (System.nanoTime() - saveStartNs) / 1_000_000.0
                    perfLogger.logSave(
                        fileName = updatedItem.name,
                        bytes = contentToSave.length,
                        ioMs = ioMs,
                        totalMs = totalMs,
                        tabsSaved = 1
                    )
                    onResult(Result.success(Unit))
                },
                onFailure = { err ->
                    updateTabById(tabId) { current ->
                        current.copy(isSaving = false, justSaved = false)
                    }
                    _statusMessage.value = err.message ?: "Failed to save ${tab.fileItem.name}"
                    onResult(Result.failure(err))
                }
            )
        }
    }

    fun saveAllDirtyTabs() {
        val dirtyTabs = _openTabs.value.filter { tab ->
            val currentText = (tabBuffers[tab.id] ?: tab.value).text
            !tab.isLoading && !tab.isSaving && !tab.isBinary && !tab.isTruncated && tab.error == null &&
                currentText != tab.savedContent
        }
        if (dirtyTabs.isEmpty()) return

        viewModelScope.launch {
            var savedCount = 0
            var failedCount = 0
            var shouldRefreshProjects = _detectedProjects.value.isEmpty()
            var needsExplorerReload = false
            val explorerDirNorm = _selectedWorkspace.value?.let { normalizePathString(currentExplorerDirPath(it)) }
            val showHidden = appSettings.workspaceShowHiddenFiles.value

            for (tabSnapshot in dirtyTabs) {
                val currentTab = _openTabs.value.firstOrNull { it.id == tabSnapshot.id } ?: continue
                if (currentTab.isLoading || currentTab.isSaving ||
                    currentTab.isBinary || currentTab.isTruncated || currentTab.error != null
                ) {
                    continue
                }
                val latestValue = tabBuffers[currentTab.id] ?: currentTab.value
                val contentToSave = latestValue.text
                if (contentToSave == currentTab.savedContent) continue

                val tabId = currentTab.id
                val workspacePath = currentTab.workspacePath
                justSavedJobs.remove(tabId)?.cancel()
                updateTabById(tabId) { current ->
                    current.copy(
                        value = latestValue,
                        isSaving = true,
                        justSaved = false,
                        canUndoSnapshot = current.history.canUndo,
                        canRedoSnapshot = current.history.canRedo
                    )
                }

                val relPath = withContext(Dispatchers.IO) {
                    computeRelativePath(workspacePath, tabId)
                }
                val saveRes = workspaceManager.saveFileContent(
                    workspacePath = workspacePath,
                    relativePath = relPath,
                    content = contentToSave
                )
                saveRes.fold(
                    onSuccess = { updatedItem ->
                        savedCount++
                        notifyWebServerRootsForFile(tabId, workspacePath)
                        updateTabById(tabId) { current ->
                            val bufferAfterSave = tabBuffers[tabId] ?: current.value
                            current.copy(
                                fileItem = updatedItem,
                                savedContent = contentToSave,
                                value = bufferAfterSave,
                                isSaving = false,
                                justSaved = bufferAfterSave.text == contentToSave,
                                lastKnownModifiedMs = updatedItem.lastModified,
                                canUndoSnapshot = current.history.canUndo,
                                canRedoSnapshot = current.history.canRedo
                            )
                        }
                        if (_externalChangeTabId.value == tabId) {
                            _externalChangeTabId.value = null
                        }
                        scheduleJustSavedReset(tabId)
                        if (!updateExplorerEntryInPlace(tabId, updatedItem)) {
                            if (explorerDirNorm != null &&
                                normalizePathString(File(updatedItem.path).parent.orEmpty()) == explorerDirNorm &&
                                (showHidden || !updatedItem.name.startsWith("."))
                            ) {
                                needsExplorerReload = true
                            }
                        }
                        if (isWebProjectRelevantFile(updatedItem.name)) {
                            shouldRefreshProjects = true
                        }
                    },
                    onFailure = { err ->
                        failedCount++
                        updateTabById(tabId) { current ->
                            current.copy(isSaving = false, justSaved = false)
                        }
                        _statusMessage.value = err.message ?: "Failed to save ${currentTab.fileItem.name}"
                    }
                )
            }

            if (needsExplorerReload) {
                loadExplorerEntries()
            }
            if (shouldRefreshProjects && savedCount > 0) {
                refreshDetectedProjects()
            }
            if (savedCount > 0 && failedCount == 0) {
                _statusMessage.value = if (savedCount == 1) "Saved 1 file" else "Saved $savedCount files"
            }
        }
    }

    fun toggleActiveTabWordWrap() {
        val tab = activeTab() ?: return
        val nextWrap = !tab.wordWrap
        appSettings.setCodePreviewWordWrap(nextWrap)
        updateTabById(tab.id) { current ->
            current.copy(wordWrap = nextWrap)
        }
    }

    fun setActiveTabFindQuery(query: String) {
        val tab = activeTab() ?: return
        updateTabById(tab.id) { current ->
            current.copy(findQuery = query, activeFindMatchIndex = 0)
        }
    }

    fun toggleActiveTabFindMatchCase() {
        val tab = activeTab() ?: return
        updateTabById(tab.id) { current ->
            current.copy(findMatchCase = !current.findMatchCase, activeFindMatchIndex = 0)
        }
    }

    fun toggleActiveTabFindWholeWord() {
        val tab = activeTab() ?: return
        updateTabById(tab.id) { current ->
            current.copy(findWholeWord = !current.findWholeWord, activeFindMatchIndex = 0)
        }
    }

    fun toggleActiveTabFindUseRegex() {
        val tab = activeTab() ?: return
        updateTabById(tab.id) { current ->
            current.copy(findUseRegex = !current.findUseRegex, activeFindMatchIndex = 0)
        }
    }

    fun convertActiveTabLineEnding() {
        val tab = activeTab() ?: return
        if (tab.isLoading || tab.isBinary || tab.isTruncated || tab.error != null) return
        val currentValue = tabBuffers[tab.id] ?: tab.value
        val isCrlf = CodeEditorTextOps.detectLineEnding(currentValue.text) == "CRLF"
        val targetCrlf = !isCrlf
        val convertedText = CodeEditorTextOps.convertLineEnding(currentValue.text, targetCrlf = targetCrlf)
        if (convertedText == currentValue.text) return
        val updated = TextFieldValue(
            text = convertedText,
            selection = TextRange(currentValue.selection.start.coerceIn(0, convertedText.length))
        )
        tab.history.record(updated, forceSnapshot = true)
        justSavedJobs.remove(tab.id)?.cancel()
        tabBuffers[tab.id] = updated
        _activeEditorValue.value = updated
        updateTabById(tab.id) { current ->
            current.copy(
                value = updated,
                justSaved = false,
                historyRevision = current.historyRevision + 1,
                canUndoSnapshot = current.history.canUndo,
                canRedoSnapshot = current.history.canRedo
            )
        }
        _statusMessage.value = if (targetCrlf) "Line endings converted to CRLF" else "Line endings converted to LF"
    }

    fun refreshActiveTabOutline() {
        val tab = activeTab()
        if (tab == null || tab.isBinary || tab.error != null) {
            outlineJob?.cancel()
            _outlineSymbols.value = emptyList()
            _isOutlineLoading.value = false
            return
        }
        val text = (tabBuffers[tab.id] ?: tab.value).text
        val ext = tab.fileItem.extension.ifBlank {
            tab.fileItem.name.substringAfterLast('.', "")
        }
        val targetTabId = tab.id
        outlineJob?.cancel()
        outlineJob = viewModelScope.launch {
            _isOutlineLoading.value = true
            try {
                val symbols = workspaceManager.extractCodeStructure(text, ext)
                ensureActive()
                if (_activeTabId.value == targetTabId) {
                    _outlineSymbols.value = symbols
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error extracting outline for $targetTabId: ${e.message}", e)
                if (_activeTabId.value == targetTabId) {
                    _outlineSymbols.value = emptyList()
                }
            } finally {
                if (outlineJob === coroutineContext[Job]) {
                    _isOutlineLoading.value = false
                }
            }
        }
    }

    fun checkActiveTabExternalChange() {
        val tab = activeTab() ?: return
        if (tab.isLoading || tab.isSaving || tab.lastKnownModifiedMs <= 0L) return
        val targetTabId = tab.id
        val knownModifiedMs = tab.lastKnownModifiedMs
        externalCheckJob?.cancel()
        externalCheckJob = viewModelScope.launch {
            val currentModifiedMs = withContext(Dispatchers.IO) {
                val file = File(targetTabId)
                if (file.exists() && file.isFile) file.lastModified() else 0L
            }
            val latestTab = _openTabs.value.firstOrNull { it.id == targetTabId } ?: return@launch
            if (!latestTab.isSaving &&
                !latestTab.isLoading &&
                latestTab.lastKnownModifiedMs == knownModifiedMs &&
                currentModifiedMs > knownModifiedMs
            ) {
                _externalChangeTabId.value = targetTabId
            }
        }
    }

    fun dismissExternalChangeNotice() {
        val dismissedTabId = _externalChangeTabId.value
        _externalChangeTabId.value = null
        if (dismissedTabId != null) {
            viewModelScope.launch {
                val currentModifiedMs = withContext(Dispatchers.IO) {
                    val file = File(dismissedTabId)
                    if (file.exists() && file.isFile) file.lastModified() else 0L
                }
                if (currentModifiedMs > 0L) {
                    updateTabById(dismissedTabId) { current ->
                        current.copy(lastKnownModifiedMs = maxOf(current.lastKnownModifiedMs, currentModifiedMs))
                    }
                }
            }
        }
    }

    fun reloadFromExternalChange(tabId: String) {
        if (_externalChangeTabId.value == tabId) {
            _externalChangeTabId.value = null
        }
        reloadTab(tabId)
    }

    fun stepActiveTabFindMatch(delta: Int, totalMatches: Int) {
        val tab = activeTab() ?: return
        val nextIndex = if (totalMatches <= 0) {
            0
        } else {
            ((tab.activeFindMatchIndex + delta) % totalMatches + totalMatches) % totalMatches
        }
        updateTabById(tab.id) { current ->
            current.copy(activeFindMatchIndex = nextIndex)
        }
    }

    fun createFile(
        fileName: String,
        initialContent: String = "",
        openAfterCreate: Boolean = true,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        val ws = _selectedWorkspace.value
        if (ws == null) {
            val err = IllegalStateException("No workspace selected")
            _statusMessage.value = err.message
            onResult(Result.failure(err))
            return
        }
        val dirPath = currentExplorerDirPath(ws)
        viewModelScope.launch {
            val res = workspaceManager.createFile(
                folderPath = dirPath,
                fileName = fileName,
                content = initialContent,
                workspacePath = ws.path
            )
            res.fold(
                onSuccess = { created ->
                    loadExplorerEntries()
                    refreshDetectedProjects()
                    if (openAfterCreate) {
                        val item = WorkspaceFileItem(
                            name = created.name,
                            path = created.absolutePath,
                            isDirectory = false,
                            sizeBytes = created.length(),
                            lastModified = created.lastModified(),
                            extension = created.extension.lowercase(Locale.ROOT),
                            childCount = null
                        )
                        openFileInWorkspace(item, ws.path)
                    }
                    onResult(Result.success(Unit))
                },
                onFailure = { err ->
                    _statusMessage.value = err.message ?: "Failed to create file"
                    onResult(Result.failure(err))
                }
            )
        }
    }

    fun createFolder(
        dirName: String,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        val ws = _selectedWorkspace.value
        if (ws == null) {
            val err = IllegalStateException("No workspace selected")
            _statusMessage.value = err.message
            onResult(Result.failure(err))
            return
        }
        val dirPath = currentExplorerDirPath(ws)
        viewModelScope.launch {
            val res = workspaceManager.createDirectory(
                folderPath = dirPath,
                dirName = dirName,
                workspacePath = ws.path
            )
            res.fold(
                onSuccess = {
                    loadExplorerEntries()
                    refreshDetectedProjects()
                    onResult(Result.success(Unit))
                },
                onFailure = { err ->
                    _statusMessage.value = err.message ?: "Failed to create folder"
                    onResult(Result.failure(err))
                }
            )
        }
    }

    fun renameEntry(
        entry: WorkspaceFileItem,
        newName: String,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        val ws = _selectedWorkspace.value
        if (ws == null) {
            val err = IllegalStateException("No workspace selected")
            _statusMessage.value = err.message
            onResult(Result.failure(err))
            return
        }
        val cleanNew = newName.trim()
        if (cleanNew.isEmpty() || cleanNew == "." || cleanNew == ".." || cleanNew == ".git" ||
            cleanNew.contains('/') || cleanNew.contains('\\') || cleanNew.contains('\u0000')
        ) {
            val err = IllegalArgumentException("Invalid name: $newName")
            _statusMessage.value = err.message
            onResult(Result.failure(err))
            return
        }

        viewModelScope.launch {
            val (relPath, oldCanonical) = withContext(Dispatchers.IO) {
                computeRelativePath(ws.path, entry.path) to canonicalizePath(entry.path)
            }
            val res = workspaceManager.renameEntry(ws, relPath, cleanNew)
            res.fold(
                onSuccess = {
                    val newCanonical = withContext(Dispatchers.IO) {
                        val parentDir = File(oldCanonical).parentFile ?: File(ws.path)
                        canonicalizePath(File(parentDir, cleanNew).absolutePath)
                    }

                    val activeBefore = _activeTabId.value
                    var newActiveId = activeBefore
                    val extChangeBefore = _externalChangeTabId.value
                    var newExtChangeId = extChangeBefore
                    val tabsToReload = mutableListOf<String>()
                    val tabsToResetJustSaved = mutableListOf<String>()

                    _openTabs.update { tabs ->
                        tabs.map { tab ->
                            when {
                                !entry.isDirectory && tab.id == oldCanonical -> {
                                    tabBuffers.remove(oldCanonical)?.let { buf ->
                                        tabBuffers[newCanonical] = buf
                                    }
                                    val hadJustSavedJob = justSavedJobs.remove(oldCanonical)?.let { job ->
                                        job.cancel()
                                        true
                                    } ?: false
                                    if (hadJustSavedJob || tab.justSaved) {
                                        tabsToResetJustSaved.add(newCanonical)
                                    }
                                    tabLoadJobs.remove(oldCanonical)?.let { job ->
                                        job.cancel()
                                        tabsToReload.add(newCanonical)
                                    }
                                    if (activeBefore == oldCanonical) {
                                        newActiveId = newCanonical
                                    }
                                    if (extChangeBefore == oldCanonical) {
                                        newExtChangeId = newCanonical
                                    }
                                    tab.copy(
                                        id = newCanonical,
                                        fileItem = tab.fileItem.copy(
                                            name = cleanNew,
                                            path = newCanonical,
                                            extension = cleanNew.substringAfterLast('.', "").lowercase(Locale.ROOT)
                                        )
                                    )
                                }
                                entry.isDirectory && isPathInsideNormalized(tab.id, oldCanonical) -> {
                                    val suffix = computeRelativePathNormalized(oldCanonical, tab.id)
                                    val updatedTabId = if (suffix.isEmpty()) {
                                        newCanonical
                                    } else {
                                        File(newCanonical, suffix).absolutePath
                                    }
                                    val oldTabId = tab.id
                                    tabBuffers.remove(oldTabId)?.let { buf ->
                                        tabBuffers[updatedTabId] = buf
                                    }
                                    val hadJustSavedJob = justSavedJobs.remove(oldTabId)?.let { job ->
                                        job.cancel()
                                        true
                                    } ?: false
                                    if (hadJustSavedJob || tab.justSaved) {
                                        tabsToResetJustSaved.add(updatedTabId)
                                    }
                                    tabLoadJobs.remove(oldTabId)?.let { job ->
                                        job.cancel()
                                        tabsToReload.add(updatedTabId)
                                    }
                                    if (activeBefore == oldTabId) {
                                        newActiveId = updatedTabId
                                    }
                                    if (extChangeBefore == oldTabId) {
                                        newExtChangeId = updatedTabId
                                    }
                                    tab.copy(
                                        id = updatedTabId,
                                        fileItem = tab.fileItem.copy(path = updatedTabId)
                                    )
                                }
                                else -> tab
                            }
                        }
                    }

                    if (newActiveId != activeBefore) {
                        _activeTabId.value = newActiveId
                    }
                    if (newExtChangeId != extChangeBefore) {
                        _externalChangeTabId.value = newExtChangeId
                    }
                    tabsToResetJustSaved.forEach { scheduleJustSavedReset(it) }
                    tabsToReload.forEach { reloadTab(it) }

                    val currentSub = _explorerSubpath.value
                    if (relPath.isNotEmpty() && (currentSub == relPath || currentSub.startsWith("$relPath/"))) {
                        val newRel = if (relPath.contains('/')) {
                            "${relPath.substringBeforeLast('/')}/$cleanNew"
                        } else {
                            cleanNew
                        }
                        val suffix = currentSub.removePrefix(relPath)
                        _explorerSubpath.value = "$newRel$suffix"
                    }

                    loadExplorerEntries()
                    if (entry.isDirectory ||
                        _detectedProjects.value.isEmpty() ||
                        isWebProjectRelevantFile(entry.name) ||
                        isWebProjectRelevantFile(cleanNew)
                    ) {
                        refreshDetectedProjects()
                    }
                    onResult(Result.success(Unit))
                },
                onFailure = { err ->
                    _statusMessage.value = err.message ?: "Failed to rename ${entry.name}"
                    onResult(Result.failure(err))
                }
            )
        }
    }

    fun deleteEntry(
        entry: WorkspaceFileItem,
        onResult: (Result<Unit>) -> Unit = {}
    ) {
        val ws = _selectedWorkspace.value
        if (ws == null) {
            val err = IllegalStateException("No workspace selected")
            _statusMessage.value = err.message
            onResult(Result.failure(err))
            return
        }
        viewModelScope.launch {
            val relPath = withContext(Dispatchers.IO) {
                computeRelativePath(ws.path, entry.path)
            }
            val res = workspaceManager.deleteEntry(ws, relPath)
            res.fold(
                onSuccess = {
                    val targetCanonical = withContext(Dispatchers.IO) {
                        canonicalizePath(entry.path)
                    }
                    val tabsToClose = _openTabs.value.filter { tab ->
                        tab.id == targetCanonical ||
                            (entry.isDirectory && isPathInsideNormalized(tab.id, targetCanonical))
                    }.map { it.id }
                    tabsToClose.forEach { closeTab(it) }

                    val currentSub = _explorerSubpath.value
                    if (currentSub == relPath || currentSub.startsWith("$relPath/")) {
                        _explorerSubpath.value = if (relPath.contains('/')) {
                            relPath.substringBeforeLast('/')
                        } else {
                            ""
                        }
                    }

                    loadExplorerEntries()
                    refreshDetectedProjects()
                    onResult(Result.success(Unit))
                },
                onFailure = { err ->
                    _statusMessage.value = err.message ?: "Failed to delete ${entry.name}"
                    onResult(Result.failure(err))
                }
            )
        }
    }

    fun resolveRunTargetForActiveTab(): DetectedWebProject? {
        val tab = activeTab()
        val projects = _detectedProjects.value
        if (tab == null) {
            return projects.singleOrNull()
        }

        val ext = tab.fileItem.extension.ifBlank {
            tab.fileItem.name.substringAfterLast('.', "")
        }.lowercase(Locale.ROOT)

        if (ext == "html" || ext == "htm") {
            val parentDir = File(tab.id).parentFile
            val parentPath = parentDir?.toPath()?.toAbsolutePath()?.normalize()?.toString()
                ?: tab.workspacePath
            val relLabel = computeRelativePathNormalized(tab.workspacePath, parentPath).ifEmpty { "." }
            return DetectedWebProject(
                kind = WebProjectKind.STATIC,
                command = "",
                defaultPort = DEFAULT_STATIC_PORT,
                entryHint = tab.fileItem.name,
                projectRootPath = parentPath,
                relativeLabel = relLabel,
                entryFile = tab.fileItem.name
            )
        }

        val containingProject = projects
            .filter { it.projectRootPath.isNotBlank() && isPathInsideNormalized(tab.id, it.projectRootPath) }
            .maxByOrNull { it.projectRootPath.length }

        return containingProject ?: projects.singleOrNull()
    }

    fun refreshDetectedProjects() {
        val ws = _selectedWorkspace.value
        if (ws == null) {
            _detectedProjects.value = emptyList()
            return
        }
        projectsScanJob?.cancel()
        projectsScanJob = viewModelScope.launch {
            try {
                val scanStartNs = System.nanoTime()
                val found = withContext(Dispatchers.IO) {
                    webDevServerManager.scanRunnableProjects(ws.path)
                }
                val scanMs = (System.nanoTime() - scanStartNs) / 1_000_000.0
                ensureActive()
                val currentWs = _selectedWorkspace.value
                if (currentWs != null && sameNormalizedPath(currentWs.path, ws.path)) {
                    _detectedProjects.value = found
                }
                perfLogger.logProjectScan(ws.name, found.size, scanMs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error scanning runnable web projects: ${e.message}", e)
            }
        }
    }

    fun startWebPreview(
        project: DetectedWebProject,
        customCommand: String? = null,
        port: Int? = null
    ) {
        val ws = _selectedWorkspace.value
        val targetRoot = project.projectRootPath.ifBlank { ws?.path.orEmpty() }
        if (targetRoot.isBlank()) {
            _statusMessage.value = "No project directory selected"
            return
        }
        val baseName = ws?.name ?: File(targetRoot).name.ifBlank { "Workspace" }
        val displayName = if (project.relativeLabel.isNotBlank() && project.relativeLabel != ".") {
            "$baseName/${project.relativeLabel}"
        } else {
            baseName
        }
        webDevServerManager.startServer(
            workspacePath = targetRoot,
            workspaceName = displayName,
            customCommand = customCommand,
            preferredPort = port,
            entryRelativePath = project.entryFile
        )
    }

    fun stopWebPreview() {
        webDevServerManager.stopServer()
    }

    fun clearWebPreviewLogs() {
        webDevServerManager.clearLogs()
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    private fun loadExplorerEntries() {
        val ws = _selectedWorkspace.value
        if (ws == null) {
            _explorerEntries.value = emptyList()
            _isExplorerLoading.value = false
            return
        }
        val subpath = _explorerSubpath.value
        val targetDir = currentExplorerDirPath(ws)
        val showHidden = appSettings.workspaceShowHiddenFiles.value

        explorerJob?.cancel()
        explorerJob = viewModelScope.launch {
            _isExplorerLoading.value = true
            try {
                val listStartNs = System.nanoTime()
                val items = workspaceManager.listFiles(
                    folderPath = targetDir,
                    showHidden = showHidden,
                    workspacePath = ws.path
                )
                val listMs = (System.nanoTime() - listStartNs) / 1_000_000.0
                ensureActive()
                val currentWs = _selectedWorkspace.value
                if (currentWs != null &&
                    sameNormalizedPath(currentWs.path, ws.path) &&
                    _explorerSubpath.value == subpath
                ) {
                    _explorerEntries.value = items
                }
                perfLogger.logExplorerList(subpath, items.size, listMs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Error loading explorer entries for $targetDir: ${e.message}", e)
            } finally {
                if (explorerJob === coroutineContext[Job]) {
                    _isExplorerLoading.value = false
                }
            }
        }
    }

    private fun flushTabBuffer(tabId: String?) {
        if (tabId == null) return
        val buffered = tabBuffers[tabId] ?: return
        val currentTab = _openTabs.value.firstOrNull { it.id == tabId } ?: return
        if (currentTab.value !== buffered) {
            val canUndo = currentTab.history.canUndo
            val canRedo = currentTab.history.canRedo
            updateTabById(tabId) { current ->
                current.copy(
                    value = buffered,
                    canUndoSnapshot = canUndo,
                    canRedoSnapshot = canRedo
                )
            }
        }
    }

    private suspend fun notifyWebServerRootsForFile(tabId: String, workspacePath: String) {
        val rootsToNotify = withContext(Dispatchers.IO) {
            buildList {
                add(workspacePath)
                val runningWs = webDevServerManager.state.value.workspacePath
                if (!runningWs.isNullOrBlank() && isPathInside(tabId, runningWs)) {
                    add(runningWs)
                }
                for (project in _detectedProjects.value) {
                    if (project.projectRootPath.isNotBlank() && isPathInside(tabId, project.projectRootPath)) {
                        add(project.projectRootPath)
                    }
                }
            }.distinctBy { canonicalizePath(it) }
        }
        rootsToNotify.forEach { root ->
            webDevServerManager.notifyFileSaved(root)
        }
    }

    private fun scheduleJustSavedReset(tabId: String) {
        justSavedJobs.remove(tabId)?.cancel()
        justSavedJobs[tabId] = viewModelScope.launch {
            delay(JUST_SAVED_RESET_MS)
            updateTabById(tabId) { current ->
                current.copy(justSaved = false)
            }
            if (justSavedJobs[tabId] === coroutineContext[Job]) {
                justSavedJobs.remove(tabId)
            }
        }
    }

    private fun updateExplorerEntryInPlace(tabId: String, updatedItem: WorkspaceFileItem): Boolean {
        var matched = false
        _explorerEntries.update { entries ->
            entries.map { entry ->
                if (!entry.isDirectory &&
                    (entry.path == updatedItem.path ||
                        entry.path == tabId ||
                        sameNormalizedPath(entry.path, updatedItem.path))
                ) {
                    matched = true
                    updatedItem
                } else {
                    entry
                }
            }
        }
        return matched
    }

    private fun isWebProjectRelevantFile(fileName: String): Boolean {
        val lower = fileName.lowercase(Locale.ROOT)
        return lower == "package.json" ||
            lower == "requirements.txt" ||
            lower == "app.py" ||
            lower == "manage.py" ||
            lower == "main.py" ||
            lower.startsWith("vite.config.") ||
            lower.startsWith("next.config.") ||
            lower.startsWith("server.") ||
            lower.endsWith(".html") ||
            lower.endsWith(".htm")
    }

    private fun activeTab(): EditorTab? {
        val activeId = _activeTabId.value ?: return null
        return _openTabs.value.firstOrNull { it.id == activeId }
    }

    private fun updateTabById(tabId: String, transform: (EditorTab) -> EditorTab) {
        _openTabs.update { tabs ->
            tabs.map { tab ->
                if (tab.id == tabId) transform(tab) else tab
            }
        }
    }

    private fun currentExplorerDirPath(workspace: WorkspaceFolder): String {
        val clean = sanitizeSubpath(_explorerSubpath.value).orEmpty()
        return if (clean.isEmpty()) workspace.path else File(workspace.path, clean).absolutePath
    }

    private fun resolveWorkspacePathForFile(filePath: String): String {
        val selected = _selectedWorkspace.value
        if (selected != null && isPathInsideNormalized(filePath, selected.path)) {
            return selected.path
        }
        val containing = _availableWorkspaces.value
            .filter { isPathInsideNormalized(filePath, it.path) }
            .maxByOrNull { it.path.length }
        return containing?.path ?: selected?.path ?: File(filePath).parent.orEmpty()
    }

    private fun computeRelativePathNormalized(rootPath: String, targetPath: String): String {
        return try {
            val baseNorm = File(rootPath).toPath().toAbsolutePath().normalize()
            val targetNorm = File(targetPath).toPath().toAbsolutePath().normalize()
            when {
                targetNorm == baseNorm -> ""
                targetNorm.startsWith(baseNorm) -> baseNorm.relativize(targetNorm).toString().replace('\\', '/')
                else -> ""
            }
        } catch (_: Exception) {
            val baseStr = rootPath.replace('\\', '/').trimEnd('/')
            val itemStr = targetPath.replace('\\', '/').trimEnd('/')
            when {
                itemStr == baseStr -> ""
                itemStr.startsWith("$baseStr/") -> itemStr.removePrefix("$baseStr/")
                else -> ""
            }
        }
    }

    private fun isPathInsideNormalized(targetPath: String, rootPath: String): Boolean {
        return try {
            val root = File(rootPath).toPath().toAbsolutePath().normalize()
            val target = File(targetPath).toPath().toAbsolutePath().normalize()
            target.startsWith(root)
        } catch (_: Exception) {
            val rootStr = rootPath.replace('\\', '/').trimEnd('/')
            val targetStr = targetPath.replace('\\', '/').trimEnd('/')
            targetStr == rootStr || targetStr.startsWith("$rootStr/")
        }
    }

    private fun findMatchingWorkspace(
        workspaces: List<WorkspaceFolder>,
        targetPath: String
    ): WorkspaceFolder? {
        if (targetPath.isBlank()) return null
        return workspaces.firstOrNull { it.path == targetPath }
            ?: workspaces.firstOrNull { sameNormalizedPath(it.path, targetPath) }
    }

    private fun normalizePathString(path: String): String {
        val trimmed = path.trim()
        if (trimmed.isEmpty()) return ""
        return try {
            File(trimmed).toPath().toAbsolutePath().normalize().toString()
        } catch (_: Exception) {
            trimmed.replace('\\', '/').trimEnd('/').ifEmpty { "/" }
        }
    }

    private fun sameNormalizedPath(a: String, b: String): Boolean {
        if (a == b) return true
        return normalizePathString(a) == normalizePathString(b)
    }

    private fun sanitizeSubpath(raw: String): String? {
        val trimmed = raw.trim().trimStart('/').trimEnd('/')
        if (trimmed.contains('\\') || trimmed.contains('\u0000')) return null
        if (trimmed.isEmpty()) return ""
        val segments = trimmed.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) return null
        return segments.joinToString("/")
    }

    private fun computeRelativePath(rootPath: String, targetPath: String): String {
        return try {
            val baseNorm = File(rootPath).canonicalFile.toPath().normalize()
            val targetNorm = File(targetPath).canonicalFile.toPath().normalize()
            when {
                targetNorm == baseNorm -> ""
                targetNorm.startsWith(baseNorm) -> baseNorm.relativize(targetNorm).toString().replace('\\', '/')
                else -> ""
            }
        } catch (_: Exception) {
            val baseStr = rootPath.replace('\\', '/').trimEnd('/')
            val itemStr = targetPath.replace('\\', '/').trimEnd('/')
            when {
                itemStr == baseStr -> ""
                itemStr.startsWith("$baseStr/") -> itemStr.removePrefix("$baseStr/")
                else -> ""
            }
        }
    }

    private fun isPathInside(targetPath: String, rootPath: String): Boolean {
        return try {
            val root = File(rootPath).canonicalFile.toPath().normalize()
            val target = File(targetPath).canonicalFile.toPath().normalize()
            target.startsWith(root)
        } catch (_: Exception) {
            val rootStr = rootPath.replace('\\', '/').trimEnd('/')
            val targetStr = targetPath.replace('\\', '/').trimEnd('/')
            targetStr == rootStr || targetStr.startsWith("$rootStr/")
        }
    }

    private fun sameCanonicalPath(a: String, b: String): Boolean {
        if (a == b) return true
        return canonicalizePath(a) == canonicalizePath(b)
    }

    private fun countLinesFast(text: String): Int {
        if (text.isEmpty()) return 1
        var lines = 1
        for (i in text.indices) {
            if (text[i] == '\n') lines++
        }
        return lines
    }

    private fun totalBufferedCharsCount(): Int {
        var total = 0
        for (tab in _openTabs.value) {
            total += (tabBuffers[tab.id] ?: tab.value).text.length
        }
        return total
    }

    private fun canonicalizePath(path: String): String {
        return runCatching { File(path).canonicalPath }.getOrElse { File(path).absolutePath }
    }
}
