package com.androidworkspace.ui.editor

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WrapText
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.androidworkspace.model.WorkspaceFileItem
import com.androidworkspace.model.WorkspaceFolder
import com.androidworkspace.service.FileOpener
import com.androidworkspace.service.WebServerStatus
import com.androidworkspace.ui.chat.TwoLineMenuIcon
import com.androidworkspace.ui.components.LoadingMorphIndicator
import com.androidworkspace.ui.theme.AgyMotion
import com.androidworkspace.ui.theme.MonospaceFontFamily
import com.androidworkspace.ui.theme.onSemanticSuccessContainerColor
import com.androidworkspace.ui.theme.semanticSuccessColor
import com.androidworkspace.ui.theme.semanticSuccessContainerColor
import java.io.File
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

private val COMPACT_DRAWER_SHAPE = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp)
private val FILE_SEAT_SHAPE = RoundedCornerShape(12.dp)
private val TITLE_PILL_SHAPE = RoundedCornerShape(16.dp)
private val BADGE_RO_SHAPE = RoundedCornerShape(6.dp)
private val SAVE_BTN_SHAPE = RoundedCornerShape(14.dp)
private val TOOLBAR_ICON_SHAPE = RoundedCornerShape(14.dp)
private val OPEN_TAB_ROW_SHAPE = RoundedCornerShape(14.dp)
private val EDITOR_OPTION_PILL_SHAPE = RoundedCornerShape(14.dp)
private val BREADCRUMB_SEG_SHAPE = RoundedCornerShape(10.dp)
private val FILTER_PILL_SHAPE = RoundedCornerShape(16.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CodeEditorTopBar(
    activeTab: EditorTab?,
    openTabs: List<EditorTab>,
    selectedWorkspace: WorkspaceFolder?,
    availableWorkspaces: List<WorkspaceFolder>,
    hasDetectedProjects: Boolean,
    isExplorerOpen: Boolean,
    isActiveTabEditable: Boolean,
    isActiveTabReadable: Boolean,
    isMarkdownFile: Boolean,
    autoIndent: Boolean,
    autoPair: Boolean,
    webPreviewStatus: WebServerStatus,
    fontSizeSp: Float,
    reducedMotion: Boolean,
    isDarkTheme: Boolean,
    overflowExpanded: Boolean,
    onOpenDrawer: (() -> Unit)?,
    onToggleExplorer: () -> Unit,
    onSelectTab: (EditorTab) -> Unit,
    onSave: () -> Unit,
    onRun: () -> Unit,
    onOverflowExpandedChange: (Boolean) -> Unit,
    onOpenFindReplace: () -> Unit,
    onOpenGoToLine: () -> Unit,
    onOpenOutline: () -> Unit,
    onOpenMarkdownPreview: () -> Unit,
    onToggleWordWrap: () -> Unit,
    onToggleAutoIndent: () -> Unit,
    onToggleAutoPair: () -> Unit,
    onAdjustFontSize: (Float) -> Unit,
    onOpenExternally: () -> Unit,
    onShareFile: () -> Unit,
    onReloadActiveTab: () -> Unit,
    onNewFile: () -> Unit,
    onNewFolder: () -> Unit,
    onCloseActiveTab: () -> Unit,
    onCloseOtherTabs: () -> Unit,
    onCloseAllTabs: () -> Unit,
    onOpenPerfLogs: () -> Unit = {}
) {
    val colorScheme = MaterialTheme.colorScheme
    var quickSwitcherExpanded by remember { mutableStateOf(false) }

    val anyNonActiveDirty = remember(openTabs, activeTab?.id) {
        openTabs.any { it.id != activeTab?.id && it.isDirty }
    }
    val showRunPill = hasDetectedProjects ||
        (activeTab != null && isHtmlExtension(activeTab.fileItem)) ||
        webPreviewStatus == WebServerStatus.RUNNING

    Surface(color = colorScheme.surface) {
        Column(modifier = Modifier.fillMaxWidth()) {
            TopAppBar(
                windowInsets = TopAppBarDefaults.windowInsets.union(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
                ),
                navigationIcon = {
                    if (activeTab != null) {
                        EditorHamburgerButton(
                            isExplorerOpen = isExplorerOpen,
                            openTabCount = openTabs.size,
                            hasNonActiveDirty = anyNonActiveDirty,
                            onClick = onToggleExplorer
                        )
                    } else if (onOpenDrawer != null) {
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
                        val ext = activeTab.fileItem.extension.ifBlank {
                            activeTab.fileItem.name.substringAfterLast('.', "")
                        }
                        val (fileIcon, fileTint) = semanticFileIconAndTint(ext)

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 4.dp)
                        ) {
                            FileIdentityTitlePill(
                                fileName = activeTab.fileItem.name,
                                subtitle = when {
                                    activeTab.isSaving -> "$breadcrumb • Saving…"
                                    activeTab.isLoading -> "$breadcrumb • Loading…"
                                    else -> breadcrumb
                                },
                                fileIcon = fileIcon,
                                fileTint = fileTint,
                                isDirty = activeTab.isDirty,
                                isReadOnly = activeTab.isTruncated,
                                reducedMotion = reducedMotion,
                                onClick = { quickSwitcherExpanded = true },
                                modifier = Modifier.fillMaxWidth()
                            )

                            OpenFilesQuickSwitcherMenu(
                                expanded = quickSwitcherExpanded,
                                openTabs = openTabs,
                                activeTabId = activeTab.id,
                                availableWorkspaces = availableWorkspaces,
                                selectedWorkspace = selectedWorkspace,
                                isExplorerOpen = isExplorerOpen,
                                onSelectTab = { tab ->
                                    quickSwitcherExpanded = false
                                    onSelectTab(tab)
                                },
                                onToggleExplorer = {
                                    quickSwitcherExpanded = false
                                    onToggleExplorer()
                                },
                                onDismiss = { quickSwitcherExpanded = false }
                            )
                        }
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
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        if (activeTab == null) {
                            IconButton(
                                onClick = onToggleExplorer,
                                modifier = Modifier
                                    .size(40.dp)
                                    .minimumInteractiveComponentSize()
                                    .semantics {
                                        role = Role.Button
                                        contentDescription = if (isExplorerOpen) {
                                            "Hide workspace explorer"
                                        } else {
                                            "Open workspace explorer"
                                        }
                                    }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderOpen,
                                    contentDescription = null,
                                    tint = if (isExplorerOpen) {
                                        colorScheme.primary
                                    } else {
                                        colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        if (isActiveTabEditable && activeTab != null) {
                            SaveStatusButton(
                                isDirty = activeTab.isDirty,
                                isSaving = activeTab.isSaving,
                                justSaved = activeTab.justSaved,
                                reducedMotion = reducedMotion,
                                onClick = onSave
                            )
                        }

                        if (showRunPill) {
                            RunPreviewPill(
                                serverStatus = webPreviewStatus,
                                reducedMotion = reducedMotion,
                                isDarkTheme = isDarkTheme,
                                onClick = onRun
                            )
                        }

                        Box {
                            IconButton(
                                onClick = { onOverflowExpandedChange(true) },
                                modifier = Modifier
                                    .size(40.dp)
                                    .minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "Editor actions"
                                )
                            }
                            EditorOverflowMenu(
                                expanded = overflowExpanded,
                                activeTab = activeTab,
                                openTabCount = openTabs.size,
                                selectedWorkspace = selectedWorkspace,
                                isActiveTabReadable = isActiveTabReadable,
                                isMarkdownFile = isMarkdownFile,
                                autoIndent = autoIndent,
                                autoPair = autoPair,
                                fontSizeSp = fontSizeSp,
                                hasAppDrawer = onOpenDrawer != null,
                                onDismiss = { onOverflowExpandedChange(false) },
                                onOpenFindReplace = {
                                    onOverflowExpandedChange(false)
                                    onOpenFindReplace()
                                },
                                onOpenGoToLine = {
                                    onOverflowExpandedChange(false)
                                    onOpenGoToLine()
                                },
                                onOpenOutline = {
                                    onOverflowExpandedChange(false)
                                    onOpenOutline()
                                },
                                onOpenMarkdownPreview = {
                                    onOverflowExpandedChange(false)
                                    onOpenMarkdownPreview()
                                },
                                onToggleWordWrap = {
                                    onOverflowExpandedChange(false)
                                    onToggleWordWrap()
                                },
                                onToggleAutoIndent = {
                                    onOverflowExpandedChange(false)
                                    onToggleAutoIndent()
                                },
                                onToggleAutoPair = {
                                    onOverflowExpandedChange(false)
                                    onToggleAutoPair()
                                },
                                onAdjustFontSize = onAdjustFontSize,
                                onRun = {
                                    onOverflowExpandedChange(false)
                                    onRun()
                                },
                                onOpenExternally = {
                                    onOverflowExpandedChange(false)
                                    onOpenExternally()
                                },
                                onShareFile = {
                                    onOverflowExpandedChange(false)
                                    onShareFile()
                                },
                                onReload = {
                                    onOverflowExpandedChange(false)
                                    onReloadActiveTab()
                                },
                                onNewFile = {
                                    onOverflowExpandedChange(false)
                                    onNewFile()
                                },
                                onNewFolder = {
                                    onOverflowExpandedChange(false)
                                    onNewFolder()
                                },
                                onCloseTab = {
                                    onOverflowExpandedChange(false)
                                    onCloseActiveTab()
                                },
                                onCloseOtherTabs = {
                                    onOverflowExpandedChange(false)
                                    onCloseOtherTabs()
                                },
                                onCloseAllTabs = {
                                    onOverflowExpandedChange(false)
                                    onCloseAllTabs()
                                },
                                onOpenPerfLogs = {
                                    onOverflowExpandedChange(false)
                                    onOpenPerfLogs()
                                },
                                onOpenAppDrawer = {
                                    onOverflowExpandedChange(false)
                                    onOpenDrawer?.invoke()
                                }
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colorScheme.surface
                )
            )
            if (activeTab != null) {
                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }
    }
}

@Composable
private fun EditorHamburgerButton(
    isExplorerOpen: Boolean,
    openTabCount: Int,
    hasNonActiveDirty: Boolean,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val containerColor by animateColorAsState(
        targetValue = if (isExplorerOpen) colorScheme.primaryContainer else Color.Transparent,
        animationSpec = AgyMotion.effectsFast(),
        label = "editorHamburgerBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (isExplorerOpen) colorScheme.onPrimaryContainer else colorScheme.onSurface,
        animationSpec = AgyMotion.effectsFast(),
        label = "editorHamburgerFg"
    )

    Box(
        modifier = Modifier.padding(start = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            onClick = onClick,
            shape = TOOLBAR_ICON_SHAPE,
            color = containerColor,
            contentColor = contentColor,
            modifier = Modifier
                .size(40.dp)
                .minimumInteractiveComponentSize()
                .semantics {
                    role = Role.Button
                    contentDescription = if (isExplorerOpen) {
                        "Close editor files and options drawer"
                    } else {
                        "Open editor files and options drawer"
                    }
                }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Menu,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        if (openTabCount > 1) {
            Surface(
                shape = CircleShape,
                color = if (hasNonActiveDirty) colorScheme.tertiary else colorScheme.secondaryContainer,
                contentColor = if (hasNonActiveDirty) colorScheme.onTertiary else colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 1.dp)
                    .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 4.dp)
                ) {
                    Text(
                        text = if (openTabCount > 99) "99+" else openTabCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        } else if (hasNonActiveDirty) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 5.dp, end = 5.dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(colorScheme.tertiary)
            )
        }
    }
}

@Composable
private fun FileIdentityTitlePill(
    fileName: String,
    subtitle: String,
    fileIcon: ImageVector,
    fileTint: Color,
    isDirty: Boolean,
    isReadOnly: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = TITLE_PILL_SHAPE,
        color = colorScheme.surfaceContainerLow,
        contentColor = colorScheme.onSurface,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = modifier
            .defaultMinSize(minHeight = 42.dp)
            .semantics {
                role = Role.Button
                contentDescription = "$fileName, switch open file"
            }
    ) {
        Row(
            modifier = Modifier.padding(start = 5.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = FILE_SEAT_SHAPE,
                color = colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(32.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = fileIcon,
                        contentDescription = null,
                        tint = fileTint,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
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
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(colorScheme.tertiary)
                        )
                    }
                    if (isReadOnly) {
                        Surface(
                            shape = BADGE_RO_SHAPE,
                            color = colorScheme.secondaryContainer,
                            contentColor = colorScheme.onSecondaryContainer
                        ) {
                            Text(
                                text = "RO",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun OpenFilesQuickSwitcherMenu(
    expanded: Boolean,
    openTabs: List<EditorTab>,
    activeTabId: String,
    availableWorkspaces: List<WorkspaceFolder>,
    selectedWorkspace: WorkspaceFolder?,
    isExplorerOpen: Boolean,
    onSelectTab: (EditorTab) -> Unit,
    onToggleExplorer: () -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(min = 240.dp, max = 320.dp)
    ) {
        openTabs.forEach { tab ->
            key(tab.id) {
                val isSelected = tab.id == activeTabId
                val ext = tab.fileItem.extension.ifBlank {
                    tab.fileItem.name.substringAfterLast('.', "")
                }
                val (icon, tint) = semanticFileIconAndTint(ext)
                val pathHint = remember(tab.id, tab.workspacePath, availableWorkspaces, selectedWorkspace) {
                    buildTabBreadcrumb(tab, availableWorkspaces, selectedWorkspace)
                }
                DropdownMenuItem(
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = tab.fileItem.name,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (tab.isDirty) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(colorScheme.tertiary)
                                    )
                                }
                                if (tab.isTruncated) {
                                    Text(
                                        text = "RO",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.secondary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Text(
                                text = pathHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (isSelected) colorScheme.primary else tint,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = if (isSelected) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Active file",
                                tint = colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else null,
                    onClick = { onSelectTab(tab) }
                )
            }
        }
        HorizontalDivider()
        DropdownMenuItem(
            text = {
                Text(
                    text = if (isExplorerOpen) "Hide Files & Options Drawer" else "Show Files & Options Drawer",
                    fontWeight = FontWeight.Medium
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    tint = colorScheme.primary
                )
            },
            onClick = onToggleExplorer
        )
    }
}

@Composable
private fun SaveStatusButton(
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
        label = "saveBtnBg"
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            justSaved -> colorScheme.onTertiaryContainer
            isSaving -> colorScheme.onSecondaryContainer
            isDirty -> colorScheme.onPrimary
            else -> colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
        },
        animationSpec = AgyMotion.effectsFast(),
        label = "saveBtnFg"
    )

    Surface(
        onClick = onClick,
        enabled = isDirty && !isSaving,
        shape = SAVE_BTN_SHAPE,
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier
            .size(40.dp)
            .minimumInteractiveComponentSize()
            .semantics {
                role = Role.Button
                contentDescription = when {
                    isSaving -> "Saving file"
                    justSaved -> "Saved"
                    isDirty -> "Save changes"
                    else -> "No unsaved changes"
                }
            }
    ) {
        Box(contentAlignment = Alignment.Center) {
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
                            scaleIn(AgyMotion.spatialFastSpec(reducedMotion), initialScale = 0.88f))
                            .togetherWith(
                                fadeOut(AgyMotion.effectsFastSpec(reducedMotion)) +
                                    scaleOut(AgyMotion.spatialFastSpec(reducedMotion), targetScale = 0.88f)
                            )
                    }
                },
                label = "saveBtnMorph"
            ) { state ->
                when (state) {
                    1 -> LoadingMorphIndicator(
                        size = 16.dp,
                        color = contentColor,
                        contentDescription = null
                    )
                    2 -> Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    else -> Icon(
                        imageVector = Icons.Rounded.Save,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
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

    // Keep State<Float> un-dereferenced during composition; read .value ONLY in graphicsLayer!
    val pulseAlphaState: State<Float> = if (isRunning && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "runDotPulse")
        transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900),
                repeatMode = RepeatMode.Reverse
            ),
            label = "runDotAlpha"
        )
    } else {
        remember { mutableFloatStateOf(1f) }
    }

    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier
            .defaultMinSize(minHeight = 36.dp)
            .minimumInteractiveComponentSize()
            .semantics {
                role = Role.Button
                contentDescription = if (isRunning) "Live web preview running" else "Run web preview"
            }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (isRunning) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .graphicsLayer { alpha = pulseAlphaState.value }
                        .clip(CircleShape)
                        .background(liveGreen)
                )
            }
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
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
private fun EditorOverflowMenu(
    expanded: Boolean,
    activeTab: EditorTab?,
    openTabCount: Int,
    selectedWorkspace: WorkspaceFolder?,
    isActiveTabReadable: Boolean,
    isMarkdownFile: Boolean,
    autoIndent: Boolean,
    autoPair: Boolean,
    fontSizeSp: Float,
    hasAppDrawer: Boolean,
    onDismiss: () -> Unit,
    onOpenFindReplace: () -> Unit,
    onOpenGoToLine: () -> Unit,
    onOpenOutline: () -> Unit,
    onOpenMarkdownPreview: () -> Unit,
    onToggleWordWrap: () -> Unit,
    onToggleAutoIndent: () -> Unit,
    onToggleAutoPair: () -> Unit,
    onAdjustFontSize: (Float) -> Unit,
    onRun: () -> Unit,
    onOpenExternally: () -> Unit,
    onShareFile: () -> Unit,
    onReload: () -> Unit,
    onNewFile: () -> Unit,
    onNewFolder: () -> Unit,
    onCloseTab: () -> Unit,
    onCloseOtherTabs: () -> Unit,
    onCloseAllTabs: () -> Unit,
    onOpenPerfLogs: () -> Unit,
    onOpenAppDrawer: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(min = 240.dp)
    ) {
        DropdownMenuItem(
            text = { Text("Find & Replace") },
            leadingIcon = { Icon(Icons.Rounded.FindReplace, contentDescription = null) },
            enabled = isActiveTabReadable,
            onClick = onOpenFindReplace
        )
        DropdownMenuItem(
            text = { Text("Go to Line") },
            leadingIcon = { Icon(Icons.Rounded.FormatListNumbered, contentDescription = null) },
            enabled = isActiveTabReadable,
            onClick = onOpenGoToLine
        )
        DropdownMenuItem(
            text = { Text("Code Outline") },
            leadingIcon = { Icon(Icons.Rounded.AccountTree, contentDescription = null) },
            enabled = isActiveTabReadable,
            onClick = onOpenOutline
        )
        if (isMarkdownFile) {
            DropdownMenuItem(
                text = { Text("Markdown Preview") },
                leadingIcon = { Icon(Icons.Rounded.Preview, contentDescription = null) },
                enabled = isActiveTabReadable,
                onClick = onOpenMarkdownPreview
            )
        }
        DropdownMenuItem(
            text = { Text("Word Wrap") },
            leadingIcon = { Icon(Icons.Rounded.WrapText, contentDescription = null) },
            trailingIcon = if (activeTab?.wordWrap == true) {
                { Icon(Icons.Rounded.Check, contentDescription = null, tint = colorScheme.primary) }
            } else null,
            enabled = isActiveTabReadable,
            onClick = onToggleWordWrap
        )
        DropdownMenuItem(
            text = { Text("Auto-Indent") },
            leadingIcon = {
                Icon(Icons.AutoMirrored.Rounded.FormatIndentIncrease, contentDescription = null)
            },
            trailingIcon = if (autoIndent) {
                { Icon(Icons.Rounded.Check, contentDescription = null, tint = colorScheme.primary) }
            } else null,
            onClick = onToggleAutoIndent
        )
        DropdownMenuItem(
            text = { Text("Auto-Pair Brackets") },
            leadingIcon = { Icon(Icons.Rounded.DataObject, contentDescription = null) },
            trailingIcon = if (autoPair) {
                { Icon(Icons.Rounded.Check, contentDescription = null, tint = colorScheme.primary) }
            } else null,
            onClick = onToggleAutoPair
        )
        // Inline Font Size stepper row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Font Size",
                style = MaterialTheme.typography.bodyMedium,
                color = colorScheme.onSurface
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    onClick = { onAdjustFontSize(-1f) },
                    enabled = fontSizeSp > 10f,
                    shape = BREADCRUMB_SEG_SHAPE,
                    color = colorScheme.surfaceContainerHigh,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text(
                        text = "A-",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                Text(
                    text = "${fontSizeSp.toInt()}sp",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = MonospaceFontFamily,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Surface(
                    onClick = { onAdjustFontSize(1f) },
                    enabled = fontSizeSp < 22f,
                    shape = BREADCRUMB_SEG_SHAPE,
                    color = colorScheme.surfaceContainerHigh,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text(
                        text = "A+",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }

        HorizontalDivider()
        DropdownMenuItem(
            text = { Text("Run Live Preview") },
            leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
            onClick = onRun
        )
        DropdownMenuItem(
            text = { Text("Open Externally") },
            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null) },
            enabled = activeTab != null,
            onClick = onOpenExternally
        )
        DropdownMenuItem(
            text = { Text("Share File") },
            leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
            enabled = activeTab != null,
            onClick = onShareFile
        )
        DropdownMenuItem(
            text = { Text("Reload from Disk") },
            leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
            enabled = activeTab != null,
            onClick = onReload
        )

        HorizontalDivider()
        DropdownMenuItem(
            text = { Text("New File") },
            leadingIcon = { Icon(Icons.Rounded.NoteAdd, contentDescription = null) },
            enabled = selectedWorkspace != null,
            onClick = onNewFile
        )
        DropdownMenuItem(
            text = { Text("New Folder") },
            leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) },
            enabled = selectedWorkspace != null,
            onClick = onNewFolder
        )

        if (activeTab != null) {
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Close Tab") },
                leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null) },
                onClick = onCloseTab
            )
            if (openTabCount > 1) {
                DropdownMenuItem(
                    text = { Text("Close Other Tabs") },
                    leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null) },
                    onClick = onCloseOtherTabs
                )
            }
            DropdownMenuItem(
                text = { Text("Close All Tabs") },
                leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null) },
                onClick = onCloseAllTabs
            )
        }

        HorizontalDivider()
        DropdownMenuItem(
            text = { Text("Performance Logs") },
            leadingIcon = { Icon(Icons.Rounded.BugReport, contentDescription = null) },
            onClick = onOpenPerfLogs
        )

        if (hasAppDrawer) {
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("App Menu (Chat, Workspaces…)") },
                leadingIcon = { Icon(Icons.Rounded.Apps, contentDescription = null) },
                onClick = onOpenAppDrawer
            )
        }
    }
}

@Composable
internal fun CodeEditorCompactDrawerOverlay(
    visible: Boolean,
    reducedMotion: Boolean,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val closeThresholdPx = with(density) { 56.dp.toPx() }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = if (reducedMotion) EnterTransition.None else fadeIn(AgyMotion.effectsFastSpec(reducedMotion)),
            exit = if (reducedMotion) ExitTransition.None else fadeOut(AgyMotion.effectsFastSpec(reducedMotion))
        ) {
            val scrimInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f))
                    .clickable(
                        interactionSource = scrimInteraction,
                        indication = null,
                        onClickLabel = "Close code editor drawer",
                        onClick = onDismiss
                    )
            )
        }

        AnimatedVisibility(
            visible = visible,
            enter = if (reducedMotion) EnterTransition.None else {
                slideInHorizontally(AgyMotion.spatialDefaultSpec(reducedMotion)) { -it } +
                    fadeIn(AgyMotion.effectsFastSpec(reducedMotion))
            },
            exit = if (reducedMotion) ExitTransition.None else {
                slideOutHorizontally(AgyMotion.spatialDefaultSpec(reducedMotion)) { -it } +
                    fadeOut(AgyMotion.effectsFastSpec(reducedMotion))
            },
            modifier = Modifier.align(Alignment.CenterStart)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = COMPACT_DRAWER_SHAPE,
                tonalElevation = 2.dp,
                shadowElevation = 12.dp,
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .widthIn(max = 320.dp)
                    .fillMaxHeight()
                    .windowInsetsPadding(
                        WindowInsets.statusBars
                            .union(WindowInsets.navigationBars)
                            .union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)
                    )
                    .pointerInput(closeThresholdPx) {
                        var cumulativeDragX = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { cumulativeDragX = 0f },
                            onHorizontalDrag = { _, dragAmount ->
                                cumulativeDragX += dragAmount
                            },
                            onDragEnd = {
                                if (cumulativeDragX <= -closeThresholdPx) {
                                    onDismiss()
                                }
                                cumulativeDragX = 0f
                            },
                            onDragCancel = { cumulativeDragX = 0f }
                        )
                    }
            ) {
                content()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CodeEditorSidebar(
    availableWorkspaces: List<WorkspaceFolder>,
    selectedWorkspace: WorkspaceFolder?,
    explorerSubpath: String,
    explorerEntries: List<WorkspaceFileItem>,
    isExplorerLoading: Boolean,
    showHiddenFiles: Boolean,
    openTabs: List<EditorTab>,
    activeTabId: String?,
    activeTab: EditorTab?,
    isActiveTabReadable: Boolean,
    isMarkdownFile: Boolean,
    autoIndent: Boolean,
    autoPair: Boolean,
    fontSizeSp: Float,
    showCloseButton: Boolean,
    reducedMotion: Boolean,
    onCloseSidebar: () -> Unit,
    onOpenAppDrawer: (() -> Unit)?,
    onSelectWorkspace: (WorkspaceFolder) -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateSubpath: (String) -> Unit,
    onOpenFile: (WorkspaceFileItem) -> Unit,
    onSelectTab: (EditorTab) -> Unit,
    onSaveTabById: (String) -> Unit,
    onSaveAllDirtyTabs: () -> Unit,
    onCloseTab: (EditorTab) -> Unit,
    onCloseAllTabs: () -> Unit,
    onRequestNewFile: () -> Unit,
    onRequestNewFolder: () -> Unit,
    onToggleHiddenFiles: () -> Unit,
    onRefresh: () -> Unit,
    onRequestRename: (WorkspaceFileItem) -> Unit,
    onRequestDelete: (WorkspaceFileItem) -> Unit,
    onCopyPathFeedback: (String) -> Unit,
    onOpenFindReplace: () -> Unit,
    onOpenGoToLine: () -> Unit,
    onOpenOutline: () -> Unit,
    onOpenMarkdownPreview: () -> Unit,
    onToggleWordWrap: () -> Unit,
    onToggleAutoIndent: () -> Unit,
    onToggleAutoPair: () -> Unit,
    onRun: () -> Unit,
    onAdjustFontSize: (Float) -> Unit,
    onOpenPerfLogs: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    var workspaceMenuExpanded by remember { mutableStateOf(false) }
    var openFilesExpanded by rememberSaveable { mutableStateOf(true) }
    var fileFilterQuery by rememberSaveable { mutableStateOf("") }
    // Single hoisted menu target for the explorer LazyColumn — zero per-row menu state.
    var menuTargetEntry by remember { mutableStateOf<WorkspaceFileItem?>(null) }

    val hasAnyDirtyTab = remember(openTabs) { openTabs.any { it.isDirty && !it.isSaving } }
    val normalizedActiveTabId = remember(activeTabId) { activeTabId?.let(::normalizePathQuick) }
    val duplicateTabNames = remember(openTabs) {
        val counts = HashMap<String, Int>(openTabs.size)
        for (tab in openTabs) {
            counts[tab.fileItem.name] = (counts[tab.fileItem.name] ?: 0) + 1
        }
        counts.filterValues { it > 1 }.keys
    }
    val filteredEntries = remember(explorerEntries, fileFilterQuery) {
        val q = fileFilterQuery.trim()
        if (q.isEmpty()) {
            explorerEntries
        } else {
            explorerEntries.filter { it.name.contains(q, ignoreCase = true) }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // 1. Top Header: Workspace Switcher + App Nav button + Close button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(modifier = Modifier.weight(1f)) {
                Surface(
                    onClick = { workspaceMenuExpanded = true },
                    shape = CircleShape,
                    color = colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    modifier = Modifier.defaultMinSize(minHeight = 36.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = colorScheme.primary,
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
                            imageVector = Icons.Rounded.ArrowDropDown,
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

            if (onOpenAppDrawer != null) {
                Surface(
                    onClick = {
                        onCloseSidebar()
                        onOpenAppDrawer()
                    },
                    shape = CircleShape,
                    color = colorScheme.secondaryContainer,
                    contentColor = colorScheme.onSecondaryContainer,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 36.dp)
                        .semantics {
                            role = Role.Button
                            contentDescription = "Open app menu"
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Apps,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "App",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (showCloseButton) {
                IconButton(
                    onClick = onCloseSidebar,
                    modifier = Modifier
                        .size(36.dp)
                        .minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close drawer",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // 2. Quick Explorer Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ExplorerToolbarActionButton(
                icon = Icons.Rounded.NoteAdd,
                contentDescription = "New File",
                enabled = selectedWorkspace != null,
                isActive = false,
                onClick = onRequestNewFile,
                modifier = Modifier.weight(1f)
            )
            ExplorerToolbarActionButton(
                icon = Icons.Rounded.CreateNewFolder,
                contentDescription = "New Folder",
                enabled = selectedWorkspace != null,
                isActive = false,
                onClick = onRequestNewFolder,
                modifier = Modifier.weight(1f)
            )
            ExplorerToolbarActionButton(
                icon = if (showHiddenFiles) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                contentDescription = if (showHiddenFiles) "Hide hidden files" else "Show hidden files",
                enabled = true,
                isActive = showHiddenFiles,
                onClick = onToggleHiddenFiles,
                modifier = Modifier.weight(1f)
            )
            ExplorerToolbarActionButton(
                icon = Icons.Rounded.Refresh,
                contentDescription = "Refresh Explorer",
                enabled = true,
                isActive = false,
                onClick = onRefresh,
                modifier = Modifier.weight(1f)
            )
        }

        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.4f))

        // 3. OPEN FILES (count) Collapsible Section
        if (openTabs.isNotEmpty()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { openFilesExpanded = !openFilesExpanded }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (openFilesExpanded) {
                            Icons.Rounded.KeyboardArrowDown
                        } else {
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight
                        },
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "OPEN FILES",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = CircleShape,
                        color = colorScheme.secondaryContainer,
                        contentColor = colorScheme.onSecondaryContainer
                    ) {
                        Text(
                            text = "${openTabs.size}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (hasAnyDirtyTab) {
                        TextButton(
                            onClick = onSaveAllDirtyTabs,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 28.dp)
                        ) {
                            Text(
                                text = "Save All",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    TextButton(
                        onClick = onCloseAllTabs,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 28.dp)
                    ) {
                        Text(
                            text = "Close All",
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }

                AnimatedVisibility(
                    visible = openFilesExpanded,
                    enter = if (reducedMotion) EnterTransition.None else {
                        expandVertically(AgyMotion.spatialDefaultSpec(reducedMotion)) +
                            fadeIn(AgyMotion.effectsFastSpec(reducedMotion))
                    },
                    exit = if (reducedMotion) ExitTransition.None else {
                        shrinkVertically(AgyMotion.spatialDefaultSpec(reducedMotion)) +
                            fadeOut(AgyMotion.effectsFastSpec(reducedMotion))
                    }
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 188.dp),
                        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        items(openTabs, key = { it.id }) { tab ->
                            val isSelected = tab.id == activeTabId
                            val showSubtitle = tab.fileItem.name in duplicateTabNames
                            val dirSubtitle = if (showSubtitle) {
                                remember(tab.id, tab.workspacePath) {
                                    computeRelativeDirForTab(tab).ifEmpty { "/" }
                                }
                            } else {
                                ""
                            }
                            OpenFileSidebarRow(
                                tab = tab,
                                isSelected = isSelected,
                                dirSubtitle = dirSubtitle,
                                reducedMotion = reducedMotion,
                                onSelect = { onSelectTab(tab) },
                                onSave = { onSaveTabById(tab.id) },
                                onClose = { onCloseTab(tab) }
                            )
                        }
                    }
                }
                HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }

        // 4. WORKSPACE FILES Explorer Section
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Text(
                text = "WORKSPACE FILES",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 14.dp, end = 12.dp, top = 8.dp, bottom = 4.dp)
            )

            // Path breadcrumb bar with ArrowUpward + clickable segments
            ExplorerBreadcrumbBar(
                explorerSubpath = explorerSubpath,
                onNavigateUp = onNavigateUp,
                onNavigateSubpath = onNavigateSubpath
            )

            // Quick M3E pill file filter input
            if (selectedWorkspace != null && explorerEntries.isNotEmpty()) {
                Surface(
                    shape = FILTER_PILL_SHAPE,
                    color = colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 36.dp)
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        BasicTextField(
                            value = fileFilterQuery,
                            onValueChange = { fileFilterQuery = it },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            textStyle = MaterialTheme.typography.bodySmall.copy(
                                color = colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(colorScheme.primary),
                            decorationBox = { innerTextField ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (fileFilterQuery.isEmpty()) {
                                        Text(
                                            text = "Filter files…",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                        )
                                    }
                                    innerTextField()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 4.dp)
                        )
                        if (fileFilterQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { fileFilterQuery = "" },
                                modifier = Modifier
                                    .size(28.dp)
                                    .minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear file filter",
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.35f))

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
                            color = colorScheme.onSurfaceVariant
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
                        LoadingMorphIndicator(
                            size = 28.dp,
                            contentDescription = "Loading workspace files"
                        )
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
                                color = colorScheme.onSurfaceVariant
                            )
                            FilledTonalButton(
                                onClick = onRequestNewFile,
                                shape = CircleShape
                            ) {
                                Text("Create File")
                            }
                        }
                    }
                }

                filteredEntries.isEmpty() -> {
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
                                text = "No files matching \"$fileFilterQuery\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                            FilledTonalButton(
                                onClick = { fileFilterQuery = "" },
                                shape = CircleShape
                            ) {
                                Text("Clear Filter")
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
                        items(filteredEntries, key = { it.path }) { entry ->
                            val isActiveFile = !entry.isDirectory &&
                                normalizedActiveTabId != null &&
                                normalizePathQuick(entry.path) == normalizedActiveTabId
                            val isMenuOpen = menuTargetEntry?.path == entry.path

                            ExplorerEntryRow(
                                item = entry,
                                isActive = isActiveFile,
                                isMenuOpen = isMenuOpen,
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
                                },
                                onOpenMenu = { menuTargetEntry = entry },
                                onDismissMenu = { menuTargetEntry = null },
                                onRename = {
                                    menuTargetEntry = null
                                    onRequestRename(entry)
                                },
                                onCopyPath = {
                                    menuTargetEntry = null
                                    clipboardManager.setText(AnnotatedString(entry.path))
                                    onCopyPathFeedback("Copied path: ${entry.name}")
                                },
                                onShare = {
                                    menuTargetEntry = null
                                    FileOpener.shareFile(
                                        context,
                                        File(entry.path),
                                        workspacePath = selectedWorkspace.path
                                    )
                                },
                                onDelete = {
                                    menuTargetEntry = null
                                    onRequestDelete(entry)
                                }
                            )
                        }
                    }
                }
            }
        }

        // 5. Pinned Bottom EDITOR OPTIONS Strip
        HorizontalDivider(color = colorScheme.outlineVariant.copy(alpha = 0.4f))
        Surface(
            color = colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "EDITOR OPTIONS",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    EditorOptionPill(
                        label = "Find",
                        icon = Icons.Rounded.Search,
                        enabled = isActiveTabReadable,
                        selected = false,
                        onClick = onOpenFindReplace
                    )
                    EditorOptionPill(
                        label = "Go to Line",
                        icon = Icons.Rounded.FormatListNumbered,
                        enabled = isActiveTabReadable,
                        selected = false,
                        onClick = onOpenGoToLine
                    )
                    EditorOptionPill(
                        label = "Outline",
                        icon = Icons.Rounded.AccountTree,
                        enabled = isActiveTabReadable,
                        selected = false,
                        onClick = onOpenOutline
                    )
                    if (isMarkdownFile) {
                        EditorOptionPill(
                            label = "Preview",
                            icon = Icons.Rounded.Preview,
                            enabled = isActiveTabReadable,
                            selected = false,
                            onClick = onOpenMarkdownPreview
                        )
                    }
                    EditorOptionPill(
                        label = "Wrap",
                        icon = Icons.Rounded.WrapText,
                        enabled = isActiveTabReadable,
                        selected = activeTab?.wordWrap == true,
                        onClick = onToggleWordWrap
                    )
                    EditorOptionPill(
                        label = "Indent",
                        icon = Icons.AutoMirrored.Rounded.FormatIndentIncrease,
                        enabled = true,
                        selected = autoIndent,
                        onClick = onToggleAutoIndent
                    )
                    EditorOptionPill(
                        label = "Pairs",
                        icon = Icons.Rounded.DataObject,
                        enabled = true,
                        selected = autoPair,
                        onClick = onToggleAutoPair
                    )
                    EditorOptionPill(
                        label = "Run",
                        icon = Icons.Rounded.PlayArrow,
                        enabled = true,
                        selected = false,
                        onClick = onRun
                    )
                    EditorOptionPill(
                        label = "Logs",
                        icon = Icons.Rounded.BugReport,
                        enabled = true,
                        selected = false,
                        onClick = onOpenPerfLogs
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            onClick = { onAdjustFontSize(-1f) },
                            enabled = fontSizeSp > 10f,
                            shape = EDITOR_OPTION_PILL_SHAPE,
                            color = colorScheme.surfaceContainerHigh,
                            contentColor = colorScheme.onSurface,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 36.dp)
                                .minimumInteractiveComponentSize()
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "A-",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                )
                            }
                        }
                        Text(
                            text = "${fontSizeSp.toInt()}sp",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonospaceFontFamily,
                            color = colorScheme.onSurfaceVariant
                        )
                        Surface(
                            onClick = { onAdjustFontSize(1f) },
                            enabled = fontSizeSp < 22f,
                            shape = EDITOR_OPTION_PILL_SHAPE,
                            color = colorScheme.surfaceContainerHigh,
                            contentColor = colorScheme.onSurface,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 36.dp)
                                .minimumInteractiveComponentSize()
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "A+",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExplorerToolbarActionButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val containerColor by animateColorAsState(
        targetValue = when {
            isActive -> colorScheme.primaryContainer
            enabled -> colorScheme.surfaceContainerHigh
            else -> colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)
        },
        animationSpec = AgyMotion.effectsFast(),
        label = "explorerActionBg"
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            isActive -> colorScheme.onPrimaryContainer
            enabled -> colorScheme.onSurface
            else -> colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        },
        animationSpec = AgyMotion.effectsFast(),
        label = "explorerActionFg"
    )

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = TOOLBAR_ICON_SHAPE,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier
            .defaultMinSize(minHeight = 36.dp)
            .minimumInteractiveComponentSize()
            .semantics {
                role = Role.Button
                this.contentDescription = contentDescription
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(vertical = 7.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun OpenFileSidebarRow(
    tab: EditorTab,
    isSelected: Boolean,
    dirSubtitle: String,
    reducedMotion: Boolean,
    onSelect: () -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val ext = tab.fileItem.extension.ifBlank { tab.fileItem.name.substringAfterLast('.', "") }
    val (icon, tint) = semanticFileIconAndTint(ext)

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.985f else 1f,
        animationSpec = AgyMotion.buttonSquish(),
        label = "openTabRowScale"
    )
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) colorScheme.primaryContainer else Color.Transparent,
        animationSpec = AgyMotion.effectsFastSpec(reducedMotion),
        label = "openTabRowBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.onSurface,
        animationSpec = AgyMotion.effectsFastSpec(reducedMotion),
        label = "openTabRowFg"
    )

    Surface(
        onClick = onSelect,
        interactionSource = interactionSource,
        shape = OPEN_TAB_ROW_SHAPE,
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier
            .defaultMinSize(minHeight = 44.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected) colorScheme.onPrimaryContainer else tint,
                modifier = Modifier.size(17.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = tab.fileItem.name,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (tab.isSaving) {
                        LoadingMorphIndicator(
                            size = 12.dp,
                            color = contentColor,
                            contentDescription = "Saving"
                        )
                    } else if (tab.isDirty) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(colorScheme.tertiary)
                        )
                    }
                }
                if (dirSubtitle.isNotEmpty()) {
                    Text(
                        text = dirSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) {
                            colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                        } else {
                            colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (tab.isDirty && !tab.isSaving) {
                IconButton(
                    onClick = onSave,
                    modifier = Modifier
                        .size(32.dp)
                        .minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Save,
                        contentDescription = "Save ${tab.fileItem.name}",
                        tint = if (isSelected) colorScheme.onPrimaryContainer else colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(32.dp)
                    .minimumInteractiveComponentSize()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close ${tab.fileItem.name}",
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun ExplorerBreadcrumbBar(
    explorerSubpath: String,
    onNavigateUp: () -> Unit,
    onNavigateSubpath: (String) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val segments = remember(explorerSubpath) {
        if (explorerSubpath.isEmpty()) emptyList() else explorerSubpath.split('/').filter { it.isNotEmpty() }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colorScheme.surfaceContainer)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        IconButton(
            onClick = onNavigateUp,
            enabled = explorerSubpath.isNotEmpty(),
            modifier = Modifier
                .size(32.dp)
                .minimumInteractiveComponentSize()
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowUpward,
                contentDescription = "Up one folder",
                modifier = Modifier.size(16.dp)
            )
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Surface(
                onClick = { onNavigateSubpath("") },
                shape = BREADCRUMB_SEG_SHAPE,
                color = if (segments.isEmpty()) colorScheme.secondaryContainer else Color.Transparent,
                contentColor = if (segments.isEmpty()) colorScheme.onSecondaryContainer else colorScheme.onSurfaceVariant
            ) {
                Text(
                    text = "/",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = MonospaceFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
            segments.forEachIndexed { index, part ->
                val targetPath = segments.subList(0, index + 1).joinToString("/")
                val isLast = index == segments.lastIndex
                Text(
                    text = "/",
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
                Surface(
                    onClick = { onNavigateSubpath(targetPath) },
                    shape = BREADCRUMB_SEG_SHAPE,
                    color = if (isLast) colorScheme.secondaryContainer else Color.Transparent,
                    contentColor = if (isLast) colorScheme.onSecondaryContainer else colorScheme.onSurfaceVariant
                ) {
                    Text(
                        text = part,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = MonospaceFontFamily,
                        fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                    )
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
    isMenuOpen: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    onOpenMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onRename: () -> Unit,
    onCopyPath: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val colorScheme = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !reducedMotion) 0.985f else 1f,
        animationSpec = AgyMotion.buttonSquish(),
        label = "explorerRowScale"
    )
    val containerColor by animateColorAsState(
        targetValue = if (isActive) {
            colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            Color.Transparent
        },
        animationSpec = AgyMotion.effectsFastSpec(reducedMotion),
        label = "explorerRowBg"
    )

    val (icon, tint) = if (item.isDirectory) {
        Icons.Rounded.Folder to colorScheme.primary
    } else {
        val ext = item.extension.ifBlank { item.name.substringAfterLast('.', "") }
        semanticFileIconAndTint(ext)
    }

    Surface(
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .combinedClickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onOpenMenu()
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
                    colorScheme.onPrimaryContainer
                } else {
                    colorScheme.onSurface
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
                        color = colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            } else {
                Text(
                    text = formatBytes(item.sizeBytes),
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = MonospaceFontFamily,
                    color = colorScheme.onSurfaceVariant
                )
            }

            Box {
                IconButton(
                    onClick = onOpenMenu,
                    modifier = Modifier
                        .size(34.dp)
                        .minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Actions for ${item.name}",
                        modifier = Modifier.size(16.dp)
                    )
                }
                if (isMenuOpen) {
                    DropdownMenu(
                        expanded = true,
                        onDismissRequest = onDismissMenu
                    ) {
                        DropdownMenuItem(
                            text = { Text(if (item.isDirectory) "Open Folder" else "Open in Editor") },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (item.isDirectory) Icons.Rounded.FolderOpen else Icons.Rounded.Code,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                onDismissMenu()
                                onClick()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.DriveFileRenameOutline,
                                    contentDescription = null
                                )
                            },
                            onClick = onRename
                        )
                        DropdownMenuItem(
                            text = { Text("Copy Path") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = null
                                )
                            },
                            onClick = onCopyPath
                        )
                        if (!item.isDirectory) {
                            DropdownMenuItem(
                                text = { Text("Share") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Share,
                                        contentDescription = null
                                    )
                                },
                                onClick = onShare
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Delete",
                                    color = colorScheme.error
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = null,
                                    tint = colorScheme.error
                                )
                            },
                            onClick = onDelete
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorOptionPill(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val containerColor by animateColorAsState(
        targetValue = when {
            selected -> colorScheme.primaryContainer
            enabled -> colorScheme.surfaceContainerHigh
            else -> colorScheme.surfaceContainerHigh.copy(alpha = 0.5f)
        },
        animationSpec = AgyMotion.effectsFast(),
        label = "optionPillBg"
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            selected -> colorScheme.onPrimaryContainer
            enabled -> colorScheme.onSurface
            else -> colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        },
        animationSpec = AgyMotion.effectsFast(),
        label = "optionPillFg"
    )

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = EDITOR_OPTION_PILL_SHAPE,
        color = containerColor,
        contentColor = contentColor,
        border = if (selected) {
            BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.35f))
        } else null,
        modifier = Modifier
            .defaultMinSize(minHeight = 36.dp)
            .minimumInteractiveComponentSize()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@Composable
internal fun semanticFileIconAndTint(extension: String): Pair<ImageVector, Color> {
    return when (extension.lowercase(Locale.ROOT)) {
        "kt", "kts", "java", "py", "c", "cpp", "cc", "cxx", "h", "hpp",
        "cs", "rs", "go", "swift", "dart", "rb", "php", "scala", "lua",
        "r", "sql", "gradle", "groovy", "proto" ->
            Icons.Rounded.Code to MaterialTheme.colorScheme.primary
        "js", "jsx", "ts", "tsx", "mjs", "html", "htm", "css", "scss", "sass", "less" ->
            Icons.Rounded.Code to MaterialTheme.colorScheme.tertiary
        "json", "json5", "xml", "yaml", "yml", "toml", "ini", "conf", "cfg", "properties" ->
            Icons.Rounded.DataObject to MaterialTheme.colorScheme.secondary
        "png", "jpg", "jpeg", "webp", "gif", "bmp", "ico", "svg" ->
            Icons.Rounded.Image to MaterialTheme.colorScheme.tertiary
        "sh", "bash", "zsh", "fish", "ps1", "bat", "cmd" ->
            Icons.Rounded.Terminal to MaterialTheme.colorScheme.secondary
        else ->
            Icons.Rounded.Description to MaterialTheme.colorScheme.onSurfaceVariant
    }
}

internal fun isHtmlExtension(item: WorkspaceFileItem): Boolean {
    val ext = item.extension.ifBlank { item.name.substringAfterLast('.', "") }
        .lowercase(Locale.ROOT)
    return ext == "html" || ext == "htm"
}

internal fun isMarkdownExtension(item: WorkspaceFileItem): Boolean {
    val ext = item.extension.ifBlank { item.name.substringAfterLast('.', "") }
        .lowercase(Locale.ROOT)
    return ext == "md" || ext == "markdown"
}

internal fun normalizePathQuick(path: String): String {
    val replaced = path.replace('\\', '/')
    return if (replaced.length > 1) replaced.trimEnd('/') else replaced
}

internal fun computeRelativeDirForTab(tab: EditorTab): String {
    val normWs = normalizePathQuick(tab.workspacePath)
    val normFile = normalizePathQuick(tab.id)
    val normParent = normFile.substringBeforeLast('/', "")
    if (normParent.isEmpty() || normParent == normWs) return ""
    return if (normParent.startsWith("$normWs/")) {
        normParent.removePrefix("$normWs/")
    } else {
        normParent.substringAfterLast('/', "")
    }
}

internal fun buildTabBreadcrumb(
    tab: EditorTab,
    availableWorkspaces: List<WorkspaceFolder>,
    selectedWorkspace: WorkspaceFolder?
): String {
    val normTabWs = normalizePathQuick(tab.workspacePath)
    val wsName = availableWorkspaces.firstOrNull { normalizePathQuick(it.path) == normTabWs }?.name
        ?: selectedWorkspace?.takeIf { normalizePathQuick(it.path) == normTabWs }?.name
        ?: File(tab.workspacePath).name.ifBlank { "Workspace" }

    val relParent = computeRelativeDirForTab(tab)
    return if (relParent.isEmpty()) wsName else "$wsName/$relParent"
}

internal fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB")
    val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, 3)
    return String.format(Locale.US, "%.1f %s", bytes / 1024.0.pow(digitGroups.toDouble()), units[digitGroups])
}
