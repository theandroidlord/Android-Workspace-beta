package com.androidworkspace.ui.chat

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.androidworkspace.service.AppSettings
import com.androidworkspace.service.FileOpener
import com.androidworkspace.ui.components.LoadingMorphIndicator
import com.androidworkspace.ui.theme.AgyMotion
import com.androidworkspace.ui.theme.LocalIsDarkTheme
import com.androidworkspace.ui.theme.MonospaceFontFamily
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class AttachmentFileBadgeInfo(
    val extLabel: String,
    val icon: ImageVector,
    val containerColor: Color,
    val contentColor: Color
)

@Composable
internal fun rememberAttachmentFileBadge(fileName: String): AttachmentFileBadgeInfo {
    val ext = fileName.substringAfterLast('.', missingDelimiterValue = "")
        .lowercase(Locale.US)
        .filter { it.isLetterOrDigit() }
        .take(5)
    val cs = MaterialTheme.colorScheme
    return when (ext) {
        "pdf" -> AttachmentFileBadgeInfo(
            extLabel = "PDF",
            icon = Icons.Rounded.PictureAsPdf,
            containerColor = cs.errorContainer,
            contentColor = cs.onErrorContainer
        )
        "kt", "kts", "java", "py", "js", "jsx", "ts", "tsx", "c", "cpp", "h", "hpp",
        "rs", "go", "rb", "php", "sh", "bash", "zsh", "sql", "swift", "dart", "css",
        "scss", "html", "htm", "gradle", "properties", "toml", "ini", "conf", "diff", "patch" ->
            AttachmentFileBadgeInfo(
                extLabel = ext.uppercase(Locale.US),
                icon = Icons.Rounded.Code,
                containerColor = cs.primaryContainer,
                contentColor = cs.onPrimaryContainer
            )
        "json", "yaml", "yml", "xml", "plist" -> AttachmentFileBadgeInfo(
            extLabel = ext.uppercase(Locale.US),
            icon = Icons.Rounded.DataObject,
            containerColor = cs.tertiaryContainer,
            contentColor = cs.onTertiaryContainer
        )
        "csv", "tsv", "xlsx", "xls" -> AttachmentFileBadgeInfo(
            extLabel = ext.uppercase(Locale.US),
            icon = Icons.Rounded.TableChart,
            containerColor = cs.tertiaryContainer,
            contentColor = cs.onTertiaryContainer
        )
        "zip", "tar", "gz", "tgz", "7z", "rar", "apk" -> AttachmentFileBadgeInfo(
            extLabel = ext.uppercase(Locale.US),
            icon = Icons.Rounded.FolderZip,
            containerColor = cs.secondaryContainer,
            contentColor = cs.onSecondaryContainer
        )
        "mp3", "m4a", "wav", "ogg", "flac", "aac", "opus" -> AttachmentFileBadgeInfo(
            extLabel = ext.uppercase(Locale.US),
            icon = Icons.Rounded.AudioFile,
            containerColor = cs.secondaryContainer,
            contentColor = cs.onSecondaryContainer
        )
        "mp4", "mov", "webm", "avi", "mkv" -> AttachmentFileBadgeInfo(
            extLabel = ext.uppercase(Locale.US),
            icon = Icons.Rounded.VideoFile,
            containerColor = cs.secondaryContainer,
            contentColor = cs.onSecondaryContainer
        )
        "md", "markdown", "txt", "log", "rtf", "doc", "docx" -> AttachmentFileBadgeInfo(
            extLabel = if (ext == "markdown") "MD" else ext.uppercase(Locale.US),
            icon = Icons.Rounded.Description,
            containerColor = cs.surfaceContainerHighest,
            contentColor = cs.onSurface
        )
        else -> AttachmentFileBadgeInfo(
            extLabel = ext.ifEmpty { "FILE" }.uppercase(Locale.US),
            icon = Icons.Rounded.Description,
            containerColor = cs.surfaceContainerHighest,
            contentColor = cs.onSurfaceVariant
        )
    }
}

internal val CODE_AND_TEXT_MIME_TYPES = arrayOf(
    "text/*",
    "application/json",
    "application/xml",
    "application/javascript",
    "application/x-javascript",
    "application/typescript",
    "application/x-yaml",
    "application/x-sh",
    "application/x-python",
    "application/sql",
    "application/toml"
)

internal sealed interface AttachmentPreviewState {
    data object Loading : AttachmentPreviewState
    data class Ready(
        val bitmap: ImageBitmap,
        val originalWidth: Int,
        val originalHeight: Int,
        val fileSizeBytes: Long
    ) : AttachmentPreviewState
    data class Error(val reason: String) : AttachmentPreviewState
}

internal suspend fun decodeAttachmentPreview(
    context: Context,
    file: File,
    maxWidthPx: Int,
    maxHeightPx: Int = maxWidthPx
): AttachmentPreviewState = withContext(Dispatchers.IO) {
    try {
        val activeWorkspace = AppSettings.getInstance(context).activeWorkspace.value
        if (!FileOpener.isPathAllowed(context, file, activeWorkspace) || !file.exists() || !file.isFile) {
            return@withContext AttachmentPreviewState.Error("File is unavailable or restricted")
        }
        val fileSize = file.length()
        if (fileSize <= 0L) {
            return@withContext AttachmentPreviewState.Error("Image file is empty")
        }
        val boundsOpts = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
        val outWidth = boundsOpts.outWidth
        val outHeight = boundsOpts.outHeight
        if (outWidth <= 0 || outHeight <= 0) {
            return@withContext AttachmentPreviewState.Error("Could not decode image")
        }
        val reqW = maxWidthPx.coerceAtLeast(1)
        val reqH = maxHeightPx.coerceAtLeast(1)
        var inSampleSize = 1
        while ((outHeight / inSampleSize) > reqH * 2 || (outWidth / inSampleSize) > reqW * 2) {
            inSampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
        }
        val bitmap = BitmapFactory.decodeFile(file.absolutePath, decodeOpts)?.asImageBitmap()
            ?: return@withContext AttachmentPreviewState.Error("Could not decode image")
        AttachmentPreviewState.Ready(
            bitmap = bitmap,
            originalWidth = outWidth,
            originalHeight = outHeight,
            fileSizeBytes = fileSize
        )
    } catch (_: OutOfMemoryError) {
        AttachmentPreviewState.Error("Image is too large to preview")
    } catch (_: Exception) {
        AttachmentPreviewState.Error("Unable to load image preview")
    }
}

/**
 * Expressive M3 ModalBottomSheet opened after tapping the composer '+' button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ComposerAttachmentSheet(
    attachedImageCount: Int,
    attachedFileCount: Int,
    maxImages: Int,
    maxFiles: Int,
    onDismiss: () -> Unit,
    onPickPhotos: () -> Unit,
    onTakePhoto: () -> Unit,
    onPickFiles: () -> Unit,
    onPickCodeAndText: () -> Unit,
    onClearAll: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = LocalHapticFeedback.current
    val remainingImages = (maxImages - attachedImageCount).coerceAtLeast(0)
    val remainingFiles = (maxFiles - attachedFileCount).coerceAtLeast(0)
    val totalAttached = attachedImageCount + attachedFileCount

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = BottomSheetDefaults.ContainerColor,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header row with live quota pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Attach to prompt",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Add multiple photos, documents, or source files",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (totalAttached > 0) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(100.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest
                    ) {
                        Text(
                            text = "$attachedImageCount/$maxImages img · $attachedFileCount/$maxFiles file",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = MonospaceFontFamily
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // 2×2 Expressive Tonal Action Grid
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AttachmentSheetTile(
                        title = "Photos",
                        subtitle = if (remainingImages > 0) {
                            if (attachedImageCount > 0) "$remainingImages slots left" else "Select up to $maxImages"
                        } else {
                            "Limit reached"
                        },
                        icon = Icons.Rounded.PhotoLibrary,
                        iconContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        iconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        enabled = remainingImages > 0,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDismiss()
                            onPickPhotos()
                        }
                    )
                    AttachmentSheetTile(
                        title = "Camera",
                        subtitle = if (remainingImages > 0) "Capture a photo" else "Limit reached",
                        icon = Icons.Rounded.PhotoCamera,
                        iconContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        iconContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        enabled = remainingImages > 0,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDismiss()
                            onTakePhoto()
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AttachmentSheetTile(
                        title = "Files",
                        subtitle = if (remainingFiles > 0) {
                            if (attachedFileCount > 0) "$remainingFiles slots left" else "PDF, docs, archives"
                        } else {
                            "Limit reached"
                        },
                        icon = Icons.Rounded.AttachFile,
                        iconContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        iconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        enabled = remainingFiles > 0,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDismiss()
                            onPickFiles()
                        }
                    )
                    AttachmentSheetTile(
                        title = "Code & text",
                        subtitle = if (remainingFiles > 0) "Source, JSON, MD" else "Limit reached",
                        icon = Icons.Rounded.Code,
                        iconContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        iconContentColor = MaterialTheme.colorScheme.onSurface,
                        enabled = remainingFiles > 0,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDismiss()
                            onPickCodeAndText()
                        }
                    )
                }
            }

            // Footer constraints + optional clear-all action
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Max $maxImages images, $maxFiles files · 50 MB each",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (totalAttached > 0 && onClearAll != null) {
                    TextButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDismiss()
                            onClearAll()
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Clear all",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentSheetTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconContainerColor: Color,
    iconContentColor: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = if (isPressed && enabled) 14.dp else 20.dp,
        animationSpec = AgyMotion.spatialFast(),
        label = "attach_tile_corner"
    )
    val shape = RoundedCornerShape(corner)

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (enabled) 0.25f else 0.12f)
        ),
        modifier = modifier
            .heightIn(min = 104.dp)
            .alpha(if (enabled) 1f else 0.52f)
            .clip(shape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = androidx.compose.foundation.LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
            .semantics(mergeDescendants = true) {
                role = Role.Button
                stateDescription = if (enabled) subtitle else "Disabled, $subtitle"
            }
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = iconContainerColor,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconContentColor,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Square visual image thumbnail for the composer attachment tray.
 */
@Composable
internal fun AttachmentImageTile(
    imagePath: String,
    displayLabel: String,
    onPreview: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val tileSizeDp = 72.dp
    val decodeSizePx = remember(density) { with(density) { tileSizeDp.roundToPx() * 2 } }
    val file = remember(imagePath) { File(imagePath.removePrefix("file://").trim()) }
    val extBadge = remember(file.name) {
        file.extension.uppercase(Locale.US).takeIf { it.isNotBlank() && it.length <= 4 }
    }
    val previewState by produceState<AttachmentPreviewState>(
        initialValue = AttachmentPreviewState.Loading,
        key1 = file.absolutePath,
        key2 = decodeSizePx
    ) {
        value = decodeAttachmentPreview(context, file, decodeSizePx, decodeSizePx)
    }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = if (isPressed) 12.dp else 16.dp,
        animationSpec = AgyMotion.spatialFast(),
        label = "thumb_corner"
    )
    val tileShape = RoundedCornerShape(corner)

    Box(modifier = modifier.size(tileSizeDp)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(tileShape)
                .background(
                    when (previewState) {
                        is AttachmentPreviewState.Error -> MaterialTheme.colorScheme.errorContainer
                        else -> MaterialTheme.colorScheme.surfaceContainerHighest
                    }
                )
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
                    shape = tileShape
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.foundation.LocalIndication.current,
                    role = Role.Button,
                    onClick = onPreview
                )
                .semantics {
                    contentDescription = when (previewState) {
                        is AttachmentPreviewState.Error -> "$displayLabel failed to load. Tap to inspect."
                        else -> "Preview $displayLabel"
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = previewState,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "composer_thumb_state"
            ) { state ->
                when (state) {
                    is AttachmentPreviewState.Ready -> {
                        Image(
                            bitmap = state.bitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    is AttachmentPreviewState.Loading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            LoadingMorphIndicator(
                                size = 20.dp,
                                color = MaterialTheme.colorScheme.primary,
                                contentDescription = "Loading thumbnail"
                            )
                        }
                    }
                    is AttachmentPreviewState.Error -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.BrokenImage,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }

            if (extBadge != null && previewState is AttachmentPreviewState.Ready) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.62f),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(5.dp)
                ) {
                    Text(
                        text = extBadge,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = MonospaceFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
        }

        // Top-end floating remove badge with generous hit target
        Box(
            contentAlignment = Alignment.TopEnd,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(40.dp)
                .clip(CircleShape)
                .clickable(
                    role = Role.Button,
                    onClick = onRemove
                )
                .semantics {
                    contentDescription = "Remove $displayLabel"
                }
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.88f),
                modifier = Modifier
                    .padding(top = 4.dp, end = 4.dp)
                    .size(22.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.inverseOnSurface,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun AttachmentAddMoreTile(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        ),
        modifier = modifier
            .size(72.dp)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = "Add more attachments"
            }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

/**
 * Reusable compact file card with type-tinted extension badge, middle-ellipsized filename,
 * human-readable size metadata, and optional Remove or Open affordance.
 */
@Composable
internal fun AttachmentFileCard(
    filePath: String,
    displayLabel: String,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null,
    isUnavailable: Boolean = false,
    fillMaxWidth: Boolean = false,
    modifier: Modifier = Modifier
) {
    val file = remember(filePath) { File(filePath.removePrefix("file://").trim()) }
    val sizeBytes by produceState(initialValue = -1L, key1 = file.absolutePath) {
        value = withContext(Dispatchers.IO) {
            if (file.exists() && file.isFile) file.length() else -1L
        }
    }
    val badge = rememberAttachmentFileBadge(displayLabel.ifBlank { file.name })
    val shortName = remember(displayLabel) {
        AttachmentHelpers.middleEllipsizeFileName(displayLabel, maxLength = 24)
    }
    val subtitle = remember(badge.extLabel, sizeBytes, isUnavailable) {
        when {
            isUnavailable -> "${badge.extLabel} · Unavailable"
            sizeBytes >= 0L -> "${badge.extLabel} · ${AttachmentHelpers.formatFileSize(sizeBytes)}"
            else -> badge.extLabel
        }
    }
    val isDark = LocalIsDarkTheme.current
    val cardContainer = if (onRemove != null) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else if (isDark) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
    }
    val shape = RoundedCornerShape(14.dp)

    Surface(
        shape = shape,
        color = cardContainer,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.22f else 0.30f)
        ),
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(shape)
            .clickable(enabled = !isUnavailable, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = if (isUnavailable) {
                    "$displayLabel (unavailable)"
                } else {
                    "Open file $displayLabel"
                }
            }
    ) {
        Row(
            modifier = Modifier
                .padding(
                    start = 10.dp,
                    end = if (onRemove != null) 2.dp else 10.dp,
                    top = 8.dp,
                    bottom = 8.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (isUnavailable) {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                } else {
                    badge.containerColor
                },
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isUnavailable) Icons.Rounded.BrokenImage else badge.icon,
                        contentDescription = null,
                        tint = if (isUnavailable) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            badge.contentColor
                        },
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(
                modifier = if (fillMaxWidth) {
                    Modifier.weight(1f)
                } else {
                    Modifier.widthIn(min = 72.dp, max = 160.dp)
                },
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = shortName,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isUnavailable) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = MonospaceFontFamily
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onRemove != null) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Remove $displayLabel",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else if (!isUnavailable) {
                Spacer(modifier = Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Rounded.OpenInNew,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/**
 * Responsive multi-photo grid for sent user message bubbles.
 * - 1 image: hero card up to 220dp tall
 * - 2 images: equal 2-column side-by-side
 * - 3 images: 1 wide top + 2 square halves below
 * - 4+ images: 2×2 grid with "+N" overflow badge on the 4th tile
 */
@Composable
internal fun AttachmentImageGrid(
    imagePaths: List<String>,
    displayLabels: List<String>,
    maxBubbleWidth: Dp,
    onImageTap: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (imagePaths.isEmpty()) return
    val gridSpacing = 6.dp
    val cornerRadius = 14.dp

    when (imagePaths.size) {
        1 -> {
            AttachmentGridCell(
                imagePath = imagePaths[0],
                displayLabel = displayLabels.getOrElse(0) { "Image" },
                cornerRadius = cornerRadius,
                overflowCount = 0,
                maxWidthDp = maxBubbleWidth,
                maxHeightDp = 220.dp,
                onClick = { onImageTap(0) },
                modifier = modifier
                    .fillMaxWidth()
                    .height(190.dp)
            )
        }
        2 -> {
            Row(
                modifier = modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(gridSpacing)
            ) {
                repeat(2) { idx ->
                    AttachmentGridCell(
                        imagePath = imagePaths[idx],
                        displayLabel = displayLabels.getOrElse(idx) { "Image ${idx + 1}" },
                        cornerRadius = cornerRadius,
                        overflowCount = 0,
                        maxWidthDp = maxBubbleWidth / 2,
                        maxHeightDp = 160.dp,
                        onClick = { onImageTap(idx) },
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                    )
                }
            }
        }
        3 -> {
            Column(
                modifier = modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(gridSpacing)
            ) {
                AttachmentGridCell(
                    imagePath = imagePaths[0],
                    displayLabel = displayLabels.getOrElse(0) { "Image 1" },
                    cornerRadius = cornerRadius,
                    overflowCount = 0,
                    maxWidthDp = maxBubbleWidth,
                    maxHeightDp = 160.dp,
                    onClick = { onImageTap(0) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(136.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gridSpacing)
                ) {
                    for (idx in 1..2) {
                        AttachmentGridCell(
                            imagePath = imagePaths[idx],
                            displayLabel = displayLabels.getOrElse(idx) { "Image ${idx + 1}" },
                            cornerRadius = cornerRadius,
                            overflowCount = 0,
                            maxWidthDp = maxBubbleWidth / 2,
                            maxHeightDp = 136.dp,
                            onClick = { onImageTap(idx) },
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1.1f)
                        )
                    }
                }
            }
        }
        else -> {
            val extraCount = (imagePaths.size - 4).coerceAtLeast(0)
            Column(
                modifier = modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(gridSpacing)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gridSpacing)
                ) {
                    for (idx in 0..1) {
                        AttachmentGridCell(
                            imagePath = imagePaths[idx],
                            displayLabel = displayLabels.getOrElse(idx) { "Image ${idx + 1}" },
                            cornerRadius = cornerRadius,
                            overflowCount = 0,
                            maxWidthDp = maxBubbleWidth / 2,
                            maxHeightDp = 140.dp,
                            onClick = { onImageTap(idx) },
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gridSpacing)
                ) {
                    for (idx in 2..3) {
                        AttachmentGridCell(
                            imagePath = imagePaths[idx],
                            displayLabel = displayLabels.getOrElse(idx) { "Image ${idx + 1}" },
                            cornerRadius = cornerRadius,
                            overflowCount = if (idx == 3) extraCount else 0,
                            maxWidthDp = maxBubbleWidth / 2,
                            maxHeightDp = 140.dp,
                            onClick = { onImageTap(idx) },
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentGridCell(
    imagePath: String,
    displayLabel: String,
    cornerRadius: Dp,
    overflowCount: Int,
    maxWidthDp: Dp,
    maxHeightDp: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val file = remember(imagePath) { File(imagePath.removePrefix("file://").trim()) }
    val reqW = remember(maxWidthDp, density) { with(density) { maxWidthDp.roundToPx().coerceAtLeast(256) } }
    val reqH = remember(maxHeightDp, density) { with(density) { maxHeightDp.roundToPx().coerceAtLeast(256) } }
    val previewState by produceState<AttachmentPreviewState>(
        initialValue = AttachmentPreviewState.Loading,
        key1 = file.absolutePath,
        key2 = reqW,
        key3 = reqH
    ) {
        value = decodeAttachmentPreview(context, file, reqW, reqH)
    }

    val shape = RoundedCornerShape(cornerRadius)
    val isReady = previewState is AttachmentPreviewState.Ready
    val isError = previewState is AttachmentPreviewState.Error

    Surface(
        shape = shape,
        color = if (isError) {
            MaterialTheme.colorScheme.surfaceContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
        ),
        modifier = modifier
            .clip(shape)
            .clickable(enabled = !isError, role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = when {
                    isError -> "$displayLabel unavailable"
                    overflowCount > 0 -> "Open gallery, $overflowCount more images"
                    else -> "Open $displayLabel"
                }
            }
    ) {
        AnimatedContent(
            targetState = previewState,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "bubble_image_state"
        ) { state ->
            when (state) {
                is AttachmentPreviewState.Ready -> {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Image(
                            bitmap = state.bitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (overflowCount > 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.56f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "+$overflowCount",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
                is AttachmentPreviewState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        LoadingMorphIndicator(
                            size = 24.dp,
                            color = MaterialTheme.colorScheme.primary,
                            contentDescription = "Loading image"
                        )
                    }
                }
                is AttachmentPreviewState.Error -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BrokenImage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Unavailable",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Shared full-screen multi-image lightbox supporting swipe paging, pinch-to-zoom,
 * double-tap zoom, open-externally, optional remove (composer mode), and error states.
 */
@Composable
internal fun AttachmentImageLightbox(
    imagePaths: List<String>,
    initialIndex: Int,
    onDismiss: () -> Unit,
    onRemoveImage: ((String) -> Unit)? = null
) {
    if (imagePaths.isEmpty()) return
    val context = LocalContext.current
    val safeInitial = initialIndex.coerceIn(0, imagePaths.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeInitial) { imagePaths.size }
    var showChrome by remember { mutableStateOf(true) }
    var isCurrentPageZoomed by remember { mutableStateOf(false) }

    val currentIndex = pagerState.currentPage.coerceIn(0, imagePaths.lastIndex)
    val currentPath = imagePaths[currentIndex]
    val currentFile = remember(currentPath) { File(currentPath.removePrefix("file://").trim()) }
    val currentDisplayName = remember(currentPath, currentIndex, imagePaths.size) {
        AttachmentHelpers.formatAttachmentDisplayName(
            rawPath = currentPath,
            index = currentIndex,
            totalCount = imagePaths.size,
            isImage = true
        )
    }

    var currentMeta by remember(currentPath) { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.96f))
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !isCurrentPageZoomed,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val path = imagePaths.getOrNull(page) ?: return@HorizontalPager
                val pageDisplayName = remember(path, page, imagePaths.size) {
                    AttachmentHelpers.formatAttachmentDisplayName(
                        rawPath = path,
                        index = page,
                        totalCount = imagePaths.size,
                        isImage = true
                    )
                }
                val file = remember(path) { File(path.removePrefix("file://").trim()) }
                val previewState by produceState<AttachmentPreviewState>(
                    initialValue = AttachmentPreviewState.Loading,
                    key1 = file.absolutePath
                ) {
                    value = decodeAttachmentPreview(context, file, 1600, 1600)
                }

                LaunchedEffect(previewState, page, currentIndex) {
                    if (page == currentIndex && previewState is AttachmentPreviewState.Ready) {
                        val ready = previewState as AttachmentPreviewState.Ready
                        val sizeStr = AttachmentHelpers.formatFileSize(ready.fileSizeBytes)
                        currentMeta = "${ready.originalWidth}×${ready.originalHeight} · $sizeStr"
                    }
                }

                var scale by remember(path) { mutableFloatStateOf(1f) }
                var offset by remember(path) { mutableStateOf(Offset.Zero) }
                var containerSize by remember { mutableStateOf(IntSize.Zero) }

                LaunchedEffect(scale, page, currentIndex) {
                    if (page == currentIndex) {
                        isCurrentPageZoomed = scale > 1.02f
                    }
                }
                LaunchedEffect(currentIndex) {
                    if (page != currentIndex && scale != 1f) {
                        scale = 1f
                        offset = Offset.Zero
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { containerSize = it }
                        .pointerInput(path) {
                            detectTapGestures(
                                onTap = { showChrome = !showChrome },
                                onDoubleTap = {
                                    if (scale > 1.1f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 2.5f
                                    }
                                }
                            )
                        }
                        .pointerInput(path) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    val pointerCount = event.changes.size
                                    if (pointerCount >= 2 || scale > 1.02f) {
                                        val zoom = event.calculateZoom()
                                        val pan = event.calculatePan()
                                        val nextScale = (scale * zoom).coerceIn(1f, 4f)
                                        val maxOffsetX = ((containerSize.width * (nextScale - 1f)) / 2f).coerceAtLeast(0f)
                                        val maxOffsetY = ((containerSize.height * (nextScale - 1f)) / 2f).coerceAtLeast(0f)
                                        val nextOffset = if (nextScale > 1.01f) {
                                            Offset(
                                                x = (offset.x + pan.x).coerceIn(-maxOffsetX, maxOffsetX),
                                                y = (offset.y + pan.y).coerceIn(-maxOffsetY, maxOffsetY)
                                            )
                                        } else {
                                            Offset.Zero
                                        }
                                        scale = nextScale
                                        offset = nextOffset
                                        if (pointerCount >= 2 || scale > 1.02f) {
                                            event.changes.forEach { change ->
                                                if (change.positionChanged()) change.consume()
                                            }
                                        }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    when (val state = previewState) {
                        is AttachmentPreviewState.Loading -> {
                            LoadingMorphIndicator(
                                size = 36.dp,
                                color = Color.White,
                                contentDescription = "Loading image preview"
                            )
                        }
                        is AttachmentPreviewState.Ready -> {
                            Image(
                                bitmap = state.bitmap,
                                contentDescription = "Full size preview of $pageDisplayName",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = scale
                                        scaleY = scale
                                        translationX = offset.x
                                        translationY = offset.y
                                    }
                            )
                        }
                        is AttachmentPreviewState.Error -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.BrokenImage,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.72f),
                                    modifier = Modifier.size(48.dp)
                                )
                                Text(
                                    text = state.reason,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color.White.copy(alpha = 0.88f)
                                )
                            }
                        }
                    }
                }
            }

            // Top bar overlay with gradient scrim so icons remain legible over bright screenshots
            AnimatedVisibility(
                visible = showChrome,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                            )
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close preview",
                            tint = Color.White
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp)
                    ) {
                        val headerText = if (imagePaths.size > 1) {
                            "${currentIndex + 1} / ${imagePaths.size} · $currentDisplayName"
                        } else {
                            currentDisplayName
                        }
                        Text(
                            text = headerText,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val meta = currentMeta
                        if (!meta.isNullOrBlank()) {
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = MonospaceFontFamily
                                ),
                                color = Color.White.copy(alpha = 0.78f),
                                maxLines = 1
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            val activeWorkspace = AppSettings.getInstance(context).activeWorkspace.value
                            if (FileOpener.isPathAllowed(context, currentFile, activeWorkspace) && currentFile.exists()) {
                                FileOpener.openFile(context, currentFile, activeWorkspace)
                            }
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.OpenInNew,
                            contentDescription = "Open image externally",
                            tint = Color.White
                        )
                    }
                    if (onRemoveImage != null) {
                        IconButton(
                            onClick = { onRemoveImage(currentPath) },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Remove image",
                                tint = Color(0xFFFFB4AB)
                            )
                        }
                    }
                }
            }

            // Bottom page indicator pills for multi-image sets
            AnimatedVisibility(
                visible = showChrome && imagePaths.size > 1,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 20.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = Color.Black.copy(alpha = 0.56f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(imagePaths.size) { idx ->
                            val selected = idx == currentIndex
                            Box(
                                modifier = Modifier
                                    .size(width = if (selected) 18.dp else 6.dp, height = 6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) Color.White else Color.White.copy(alpha = 0.42f)
                                    )
                            )
                        }
                    }
                }
            }
        }
    }
}
