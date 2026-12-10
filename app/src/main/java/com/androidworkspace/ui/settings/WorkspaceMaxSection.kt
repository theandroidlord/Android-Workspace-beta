package com.androidworkspace.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.androidworkspace.runtime.OpenCodeInstallState
import com.androidworkspace.service.EngineType
import com.androidworkspace.ui.components.LoadingMorphIndicator
import com.androidworkspace.ui.terminal.AlpineQuickCommand
import com.androidworkspace.ui.theme.AgyMotion
import com.androidworkspace.ui.theme.LocalIsDarkTheme
import com.androidworkspace.ui.theme.LocalReducedMotion
import com.androidworkspace.ui.theme.onSemanticSuccessContainerColor
import com.androidworkspace.ui.theme.semanticSuccessColor
import com.androidworkspace.ui.theme.semanticSuccessContainerColor
import java.util.Locale
import kotlin.math.roundToInt

private val HeroCardShape = RoundedCornerShape(28.dp)
private val FirstGroupShape = RoundedCornerShape(
    topStart = 20.dp,
    topEnd = 20.dp,
    bottomStart = 6.dp,
    bottomEnd = 6.dp
)
private val MiddleGroupShape = RoundedCornerShape(6.dp)
private val LastGroupShape = RoundedCornerShape(
    topStart = 6.dp,
    topEnd = 6.dp,
    bottomStart = 20.dp,
    bottomEnd = 20.dp
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceMaxSection(
    workspaceMaxEnabled: Boolean,
    selectedEngine: EngineType,
    openCodeModel: String,
    openCodeInstallState: OpenCodeInstallState,
    onToggleWorkspaceMax: (Boolean) -> Unit,
    onSelectEngine: (EngineType) -> Unit,
    onOpenCodeModelChange: (String) -> Unit,
    onInstallOpenCode: () -> Unit,
    onUninstallOpenCode: () -> Unit,
    onOpenAlpineCommand: (AlpineQuickCommand) -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val isDark = LocalIsDarkTheme.current
    val colorSpec = AgyMotion.specOrSnap(
        spring<Color>(dampingRatio = 1f, stiffness = 1600f),
        reducedMotion
    )

    val heroContainerColor by animateColorAsState(
        targetValue = if (workspaceMaxEnabled) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = colorSpec,
        label = "WorkspaceMaxHeroContainer"
    )
    val heroContentColor by animateColorAsState(
        targetValue = if (workspaceMaxEnabled) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = colorSpec,
        label = "WorkspaceMaxHeroContent"
    )

    var showInstallGuidance by rememberSaveable { mutableStateOf(false) }
    var showRemoveConfirmDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(openCodeInstallState) {
        if (openCodeInstallState is OpenCodeInstallState.Ready) {
            showInstallGuidance = false
        }
    }

    Surface(
        shape = HeroCardShape,
        color = heroContainerColor,
        contentColor = heroContentColor,
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = AgyMotion.cardMorphIntSize())
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .toggleable(
                        value = workspaceMaxEnabled,
                        onValueChange = onToggleWorkspaceMax,
                        role = Role.Switch
                    )
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (workspaceMaxEnabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = if (workspaceMaxEnabled) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Android Workspace Max",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = heroContentColor
                    )
                    Text(
                        text = "Enable experimental local CLI runtimes and upcoming engines",
                        style = MaterialTheme.typography.bodySmall,
                        color = heroContentColor.copy(alpha = 0.8f)
                    )
                }

                Switch(
                    checked = workspaceMaxEnabled,
                    onCheckedChange = null,
                    thumbContent = if (workspaceMaxEnabled) {
                        {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                modifier = Modifier.size(SwitchDefaults.IconSize)
                            )
                        }
                    } else {
                        null
                    }
                )
            }

            AnimatedVisibility(
                visible = workspaceMaxEnabled,
                enter = expandVertically(animationSpec = AgyMotion.cardMorphIntSize()) +
                    fadeIn(animationSpec = AgyMotion.subtleFadeSpec()),
                exit = shrinkVertically(animationSpec = AgyMotion.cardMorphIntSize()) +
                    fadeOut(animationSpec = AgyMotion.subtleFadeSpec())
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    // 1. Active AI engine selector
                    ActiveEngineSelectorCard(
                        selectedEngine = selectedEngine,
                        openCodeInstallState = openCodeInstallState,
                        showInstallGuidance = showInstallGuidance,
                        onSelectEngine = { engine ->
                            if (engine == EngineType.OPENCODE &&
                                openCodeInstallState !is OpenCodeInstallState.Ready
                            ) {
                                showInstallGuidance = true
                            } else {
                                showInstallGuidance = false
                                onSelectEngine(engine)
                            }
                        },
                        onInstallOpenCode = {
                            showInstallGuidance = false
                            onInstallOpenCode()
                        }
                    )

                    // 2. OpenCode CLI runtime card
                    OpenCodeRuntimeCard(
                        openCodeInstallState = openCodeInstallState,
                        openCodeModel = openCodeModel,
                        isDark = isDark,
                        onOpenCodeModelChange = onOpenCodeModelChange,
                        onInstallOpenCode = onInstallOpenCode,
                        onRequestUninstall = { showRemoveConfirmDialog = true },
                        onOpenAlpineCommand = onOpenAlpineCommand
                    )

                    // 3. Codex — Upcoming
                    UpcomingEngineRow(
                        icon = Icons.Default.Terminal,
                        title = "Codex",
                        subtitle = "OpenAI coding agent integration",
                        shape = MiddleGroupShape
                    )

                    // 4. Co-pilot — Upcoming
                    UpcomingEngineRow(
                        icon = Icons.Default.Code,
                        title = "Co-pilot",
                        subtitle = "GitHub coding assistant integration",
                        shape = LastGroupShape
                    )
                }
            }
        }
    }

    if (showRemoveConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showRemoveConfirmDialog = false },
            title = { Text("Remove OpenCode runtime?") },
            text = {
                Text("This deletes the local OpenCode CLI binary from your device. Workspace files and chat history remain intact.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRemoveConfirmDialog = false
                        onUninstallOpenCode()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showRemoveConfirmDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActiveEngineSelectorCard(
    selectedEngine: EngineType,
    openCodeInstallState: OpenCodeInstallState,
    showInstallGuidance: Boolean,
    onSelectEngine: (EngineType) -> Unit,
    onInstallOpenCode: () -> Unit
) {
    val isOpenCodeReady = openCodeInstallState is OpenCodeInstallState.Ready
    Surface(
        shape = FirstGroupShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = AgyMotion.cardMorphIntSize())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "ACTIVE ENGINE",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )

            val engineOptions = listOf(
                EngineType.AGY to "Agya",
                EngineType.OPENCODE to "OpenCode"
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                engineOptions.forEachIndexed { index, (engine, label) ->
                    SegmentedButton(
                        selected = selectedEngine == engine,
                        onClick = { onSelectEngine(engine) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = engineOptions.size
                        ),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = (showInstallGuidance || selectedEngine == EngineType.OPENCODE) && !isOpenCodeReady,
                enter = expandVertically(AgyMotion.cardMorphIntSize()) + fadeIn(AgyMotion.subtleFadeSpec()),
                exit = shrinkVertically(AgyMotion.cardMorphIntSize()) + fadeOut(AgyMotion.subtleFadeSpec())
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        val guidanceText = when (openCodeInstallState) {
                            is OpenCodeInstallState.Downloading,
                            is OpenCodeInstallState.Extracting ->
                                "OpenCode is currently installing. You can select it once setup finishes."
                            else ->
                                "Install the OpenCode CLI runtime below before switching to OpenCode."
                        }
                        Text(
                            text = guidanceText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (openCodeInstallState is OpenCodeInstallState.NotInstalled ||
                            openCodeInstallState is OpenCodeInstallState.Error
                        ) {
                            TextButton(
                                onClick = onInstallOpenCode,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Install")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OpenCodeRuntimeCard(
    openCodeInstallState: OpenCodeInstallState,
    openCodeModel: String,
    isDark: Boolean,
    onOpenCodeModelChange: (String) -> Unit,
    onInstallOpenCode: () -> Unit,
    onRequestUninstall: () -> Unit,
    onOpenAlpineCommand: (AlpineQuickCommand) -> Unit
) {
    Surface(
        shape = MiddleGroupShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = AgyMotion.cardMorphIntSize())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Terminal,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "OpenCode CLI runtime",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Local coding agent executed inside Alpine Linux",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            when (openCodeInstallState) {
                OpenCodeInstallState.NotInstalled -> {
                    Text(
                        text = "Install the ARM64 OpenCode binary to run local coding sessions and custom providers.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onInstallOpenCode,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Install OpenCode",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                is OpenCodeInstallState.Downloading -> {
                    val mbDownloaded = openCodeInstallState.bytesDownloaded / (1024f * 1024f)
                    val mbTotal = openCodeInstallState.totalBytes / (1024f * 1024f)
                    val pct = (openCodeInstallState.progress * 100f).roundToInt().coerceIn(0, 100)
                    val sizeReadout = if (openCodeInstallState.totalBytes > 0L) {
                        String.format(
                            Locale.US,
                            "%.1f MB / %.1f MB (%d%%)",
                            mbDownloaded,
                            mbTotal,
                            pct
                        )
                    } else {
                        String.format(Locale.US, "%.1f MB downloaded", mbDownloaded)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        LoadingMorphIndicator(
                            size = 24.dp,
                            color = MaterialTheme.colorScheme.primary,
                            contentDescription = "Downloading OpenCode"
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = openCodeInstallState.phaseLabel.ifBlank { "Downloading OpenCode..." },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = sizeReadout,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    if (openCodeInstallState.totalBytes > 0L && openCodeInstallState.progress >= 0f) {
                        LinearProgressIndicator(
                            progress = { openCodeInstallState.progress.coerceIn(0f, 1f) },
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        LinearProgressIndicator(
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )
                    }
                }

                is OpenCodeInstallState.Extracting -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        LoadingMorphIndicator(
                            size = 24.dp,
                            color = MaterialTheme.colorScheme.primary,
                            contentDescription = "Extracting OpenCode"
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = openCodeInstallState.statusLabel.ifBlank { "Extracting OpenCode runtime..." },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (openCodeInstallState.progress > 0f) {
                                val pct = (openCodeInstallState.progress * 100f).roundToInt().coerceIn(0, 100)
                                Text(
                                    text = "$pct%",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    if (openCodeInstallState.progress > 0f) {
                        LinearProgressIndicator(
                            progress = { openCodeInstallState.progress.coerceIn(0f, 1f) },
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        LinearProgressIndicator(
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )
                    }
                }

                is OpenCodeInstallState.Ready -> {
                    val successColor = semanticSuccessColor(isDark)
                    val successBg = semanticSuccessContainerColor(isDark)
                    val onSuccessBg = onSemanticSuccessContainerColor(isDark)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = successBg
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = successColor,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Ready",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = onSuccessBg
                                )
                            }
                        }

                        if (openCodeInstallState.version.isNotBlank()) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHighest
                            ) {
                                Text(
                                    text = openCodeInstallState.version,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    val focusManager = LocalFocusManager.current
                    var draftModel by rememberSaveable { mutableStateOf(openCodeModel) }
                    var lastSyncedModel by rememberSaveable { mutableStateOf(openCodeModel) }
                    var hadFocus by remember { mutableStateOf(false) }

                    LaunchedEffect(openCodeModel) {
                        if (openCodeModel != lastSyncedModel) {
                            lastSyncedModel = openCodeModel
                            if (openCodeModel != draftModel.trim()) {
                                draftModel = openCodeModel
                            }
                        }
                    }

                    val currentDraft by rememberUpdatedState(draftModel)
                    val currentSaved by rememberUpdatedState(openCodeModel)
                    val currentOnModelChange by rememberUpdatedState(onOpenCodeModelChange)

                    val commitDraftModel = {
                        val trimmed = currentDraft.trim()
                        if (trimmed != currentDraft) {
                            draftModel = trimmed
                        }
                        lastSyncedModel = trimmed
                        if (trimmed != currentSaved) {
                            currentOnModelChange(trimmed)
                        }
                    }

                    DisposableEffect(Unit) {
                        onDispose {
                            val trimmed = currentDraft.trim()
                            if (trimmed != currentSaved) {
                                currentOnModelChange(trimmed)
                            }
                        }
                    }

                    OutlinedTextField(
                        value = draftModel,
                        onValueChange = { updated ->
                            draftModel = updated
                        },
                        label = { Text("Provider / model") },
                        placeholder = { Text("e.g. anthropic/claude-sonnet-4") },
                        supportingText = {
                            Text("Optional override passed to OpenCode")
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                commitDraftModel()
                                focusManager.clearFocus()
                            }
                        ),
                        shape = RoundedCornerShape(14.dp),
                        trailingIcon = if (draftModel.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = {
                                        draftModel = ""
                                        lastSyncedModel = ""
                                        onOpenCodeModelChange("")
                                    },
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .semantics {
                                            contentDescription = "Clear provider and model"
                                        }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = null
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focusState ->
                                if (hadFocus && !focusState.isFocused) {
                                    commitDraftModel()
                                }
                                hadFocus = focusState.isFocused
                            }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                commitDraftModel()
                                onOpenAlpineCommand(AlpineQuickCommand.OPENCODE)
                            },
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Launch OpenCode",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }

                        FilledTonalButton(
                            onClick = {
                                commitDraftModel()
                                onOpenAlpineCommand(AlpineQuickCommand.OPENCODE_AUTH)
                            },
                            shape = CircleShape,
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Key,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Configure auth",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onRequestUninstall,
                        shape = CircleShape,
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Remove OpenCode",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                is OpenCodeInstallState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = openCodeInstallState.message.ifBlank {
                                    "OpenCode installation failed."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Button(
                        onClick = onInstallOpenCode,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Retry install",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpcomingEngineRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    shape: RoundedCornerShape
) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHighest
            ) {
                Text(
                    text = "Upcoming",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}
