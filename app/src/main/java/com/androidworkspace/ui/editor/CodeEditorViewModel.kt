package com.androidworkspace.ui.editor

import android.app.Application
import android.util.Log
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.androidworkspace.model.WorkspaceFileItem
import com.androidworkspace.model.WorkspaceFolder
import com.androidworkspace.service.AppSettings
import com.androidworkspace.service.DetectedWebProject
import com.androidworkspace.service.WebDevServerManager
import com.androidworkspace.service.WebDevServerState
import com.androidworkspace.service.WebProjectKind
import com.androidworkspace.service.WorkspaceManager
import com.androidworkspace.ui.workspaces.CodeEditorHistory
import java.io.File
import java.nio.file.Files
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    val activeFindMatchIndex: Int = 0
) {
    val isDirty: Boolean
        get() = !isBinary && !isTruncated && error == null && value.text != savedContent
}

class CodeEditorViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val TAG = "CodeEditorViewModel"
        private const val JUST_SAVED_RESET_MS = 2000L
        private const val DEFAULT_STATIC_PORT = 8080
    }

    private val workspaceManager = WorkspaceManager(application)
    private val appSettings = AppSettings.getInstance(application)
    private val webDevServerManager = WebDevServerManager.getInstance(application)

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

    private val _detectedProjects = MutableStateFlow<List<DetectedWebProject>>(emptyList())
    val detectedProjects: StateFlow<List<DetectedWebProject>> = _detectedProjects.asStateFlow()

    val webDevServerState: StateFlow<WebDevServerState> = webDevServerManager.state

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private var workspacesJob: Job? = null
    private var explorerJob: Job? = null
    private var projectsScanJob: Job? = null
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
                    !sameCanonicalPath(currentWs.path, matched.path)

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
        val changed = current == null || !sameCanonicalPath(current.path, workspace.path)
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

    fun openFile(fileItem: WorkspaceFileItem) {
        if (fileItem.isDirectory) return
        val wsPath = resolveWorkspacePathForFile(fileItem.path)
        openFileInWorkspace(fileItem, wsPath)
    }

    private fun openFileInWorkspace(fileItem: WorkspaceFileItem, workspacePath: String) {
        if (fileItem.isDirectory) return
        viewModelScope.launch {
            val tabId = withContext(Dispatchers.IO) {
                val f = File(fileItem.path)
                val isSymlink = runCatching { Files.isSymbolicLink(f.toPath()) }.getOrDefault(false)
                if (isSymlink) {
                    f.absolutePath
                } else {
                    runCatching { f.canonicalPath }.getOrElse { f.absolutePath }
                }
            }

            val existing = _openTabs.value.firstOrNull { it.id == tabId }
            if (existing != null) {
                _activeTabId.value = existing.id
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

            _openTabs.update { tabs ->
                if (tabs.any { it.id == tabId }) tabs else tabs + initialTab
            }
            _activeTabId.value = tabId

            tabLoadJobs.remove(tabId)?.cancel()
            val loadJob = viewModelScope.launch {
                try {
                    val isBinary = workspaceManager.isBinaryFile(tabId, workspacePath = resolvedWsPath)
                    if (isBinary) {
                        ensureActive()
                        updateTabById(tabId) { tab ->
                            tab.copy(
                                isLoading = false,
                                isBinary = true,
                                isTruncated = false,
                                error = null
                            )
                        }
                        return@launch
                    }

                    val result = workspaceManager.readFileContentStructured(
                        filePath = tabId,
                        workspacePath = resolvedWsPath
                    )
                    ensureActive()

                    updateTabById(tabId) { tab ->
                        when {
                            result.error != null -> tab.copy(
                                isLoading = false,
                                isBinary = false,
                                isTruncated = false,
                                error = result.error
                            )
                            result.isBinary -> tab.copy(
                                isLoading = false,
                                isBinary = true,
                                isTruncated = false,
                                error = null
                            )
                            result.isTruncated -> tab.copy(
                                isLoading = false,
                                isBinary = false,
                                isTruncated = true,
                                error = null,
                                savedContent = result.content,
                                value = TextFieldValue(result.content, TextRange(0))
                            )
                            else -> tab.copy(
                                isLoading = false,
                                isBinary = false,
                                isTruncated = false,
                                error = null,
                                savedContent = result.content,
                                value = TextFieldValue(result.content, TextRange(0)),
                                history = CodeEditorHistory(
                                    initialText = result.content,
                                    initialSelection = TextRange(0)
                                ),
                                historyRevision = tab.historyRevision + 1
                            )
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Error loading file $tabId: ${e.message}", e)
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
    }

    fun selectTab(tabId: String) {
        if (_openTabs.value.any { it.id == tabId }) {
            _activeTabId.value = tabId
        }
    }

    fun clearActiveTab() {
        _activeTabId.value = null
    }

    fun closeTab(tabId: String) {
        tabLoadJobs.remove(tabId)?.cancel()
        justSavedJobs.remove(tabId)?.cancel()

        val currentTabs = _openTabs.value
        val index = currentTabs.indexOfFirst { it.id == tabId }
        if (index < 0) return

        val remaining = currentTabs.filterNot { it.id == tabId }
        _openTabs.value = remaining
        if (_activeTabId.value == tabId) {
            _activeTabId.value = if (remaining.isEmpty()) {
                null
            } else {
                remaining[index.coerceAtMost(remaining.lastIndex)].id
            }
        }
    }

    fun updateActiveTabValue(newValue: TextFieldValue) {
        val tab = activeTab() ?: return
        if (tab.isLoading || tab.isBinary || tab.isTruncated || tab.error != null) return

        val textChanged = newValue.text != tab.value.text
        tab.history.record(newValue)
        if (textChanged) {
            justSavedJobs.remove(tab.id)?.cancel()
        }

        updateTabById(tab.id) { current ->
            current.copy(
                value = newValue,
                justSaved = if (textChanged) false else current.justSaved,
                historyRevision = if (textChanged) current.historyRevision + 1 else current.historyRevision
            )
        }
    }

    fun undoActiveTab() {
        val tab = activeTab() ?: return
        if (tab.isLoading || tab.isBinary || tab.isTruncated || tab.error != null) return
        val restored = tab.history.undo(tab.value) ?: return
        justSavedJobs.remove(tab.id)?.cancel()
        updateTabById(tab.id) { current ->
            current.copy(
                value = restored,
                justSaved = false,
                historyRevision = current.historyRevision + 1
            )
        }
    }

    fun redoActiveTab() {
        val tab = activeTab() ?: return
        if (tab.isLoading || tab.isBinary || tab.isTruncated || tab.error != null) return
        val restored = tab.history.redo(tab.value) ?: return
        justSavedJobs.remove(tab.id)?.cancel()
        updateTabById(tab.id) { current ->
            current.copy(
                value = restored,
                justSaved = false,
                historyRevision = current.historyRevision + 1
            )
        }
    }

    fun saveActiveTab(onResult: (Result<Unit>) -> Unit = {}) {
        val tab = activeTab()
        if (tab == null) {
            onResult(Result.failure(IllegalStateException("No active tab")))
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

        val tabId = tab.id
        val workspacePath = tab.workspacePath
        val contentToSave = tab.value.text

        justSavedJobs.remove(tabId)?.cancel()
        updateTabById(tabId) { current ->
            current.copy(isSaving = true, justSaved = false)
        }

        viewModelScope.launch {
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

                    updateTabById(tabId) { current ->
                        current.copy(
                            fileItem = updatedItem,
                            savedContent = contentToSave,
                            isSaving = false,
                            justSaved = true
                        )
                    }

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

                    loadExplorerEntries()
                    refreshDetectedProjects()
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
                            (entry.isDirectory && isPathInside(tab.id, targetCanonical))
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
                val found = withContext(Dispatchers.IO) {
                    webDevServerManager.scanRunnableProjects(ws.path)
                }
                ensureActive()
                val currentWs = _selectedWorkspace.value
                if (currentWs != null && sameCanonicalPath(currentWs.path, ws.path)) {
                    _detectedProjects.value = found
                }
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
                val items = workspaceManager.listFiles(
                    folderPath = targetDir,
                    showHidden = showHidden,
                    workspacePath = ws.path
                )
                ensureActive()
                val currentWs = _selectedWorkspace.value
                if (currentWs != null &&
                    sameCanonicalPath(currentWs.path, ws.path) &&
                    _explorerSubpath.value == subpath
                ) {
                    _explorerEntries.value = items
                }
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
            ?: workspaces.firstOrNull { sameCanonicalPath(it.path, targetPath) }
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

    private fun canonicalizePath(path: String): String {
        return runCatching { File(path).canonicalPath }.getOrElse { File(path).absolutePath }
    }
}
