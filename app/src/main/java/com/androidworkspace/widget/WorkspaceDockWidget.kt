package com.androidworkspace.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import com.androidworkspace.R

class WorkspaceDockWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WorkspaceDockWidget()
}

class WorkspaceDockWidget : GlanceAppWidget() {

    companion object {
        private val SIZE_NARROW = DpSize(180.dp, 56.dp)
        private val SIZE_WIDE = DpSize(250.dp, 56.dp)
    }

    override val sizeMode = SizeMode.Responsive(setOf(SIZE_NARROW, SIZE_WIDE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = WidgetStateStore.readSnapshot(context)
        provideContent {
            AgyaWidgetTheme {
                WorkspaceDockContent(context = context, snapshot = snapshot)
            }
        }
    }
}

@Composable
private fun WorkspaceDockContent(
    context: Context,
    snapshot: WidgetStateSnapshot
) {
    val size = LocalSize.current
    val isNarrow = size.width < 245.dp

    val workspaces = if (snapshot.workspaces.isNotEmpty()) {
        snapshot.workspaces
    } else {
        listOf(
            WidgetWorkspaceItem(
                id = "default_home",
                name = snapshot.activeWorkspaceName.ifBlank { "Default Home" },
                path = snapshot.activeWorkspacePath,
                isExternal = false,
                exists = true
            )
        )
    }

    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .agyaWidgetRoot(padding = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left Anchor: 48dp touch target wrapping 36dp Android WorkSpace brand squircle
        Box(
            modifier = GlanceModifier
                .size(48.dp)
                .clickable(WidgetDeepLinkRouter.activityAction(context, "/chat")),
            contentAlignment = Alignment.Center
        ) {
            WorkSpaceSquircleLogo(
                size = 36.dp,
                contentDescription = "Open Android WorkSpace"
            )
        }

        Spacer(GlanceModifier.width(6.dp))

        if (workspaces.size == 1) {
            val single = workspaces.first()
            WorkspacePill(
                name = single.name,
                isActive = true,
                exists = single.exists,
                modifier = GlanceModifier.defaultWeight(),
                onClick = WidgetDeepLinkRouter.activityAction(context, "/workspace", single.path)
            )
            Spacer(GlanceModifier.width(6.dp))
            DockUtilityPill(
                label = "New",
                iconRes = R.drawable.ic_widget_add,
                contentDesc = "Create or open workspace",
                modifier = GlanceModifier.defaultWeight(),
                onClick = WidgetDeepLinkRouter.activityAction(context, "/workspaces")
            )
            if (!isNarrow) {
                Spacer(GlanceModifier.width(6.dp))
                DockUtilityPill(
                    label = "Term",
                    iconRes = R.drawable.ic_widget_terminal,
                    contentDesc = "Open Terminal",
                    modifier = GlanceModifier.defaultWeight(),
                    onClick = WidgetDeepLinkRouter.activityAction(context, "/terminal")
                )
            }
        } else {
            val maxPills = if (isNarrow) 2 else 3
            val visible = workspaces.take(maxPills)
            visible.forEachIndexed { idx, ws ->
                val isActive = ws.path == snapshot.activeWorkspacePath ||
                    (snapshot.activeWorkspacePath.isBlank() && idx == 0)
                WorkspacePill(
                    name = ws.name,
                    isActive = isActive,
                    exists = ws.exists,
                    modifier = GlanceModifier.defaultWeight(),
                    onClick = WidgetDeepLinkRouter.activityAction(context, "/workspace", ws.path)
                )
                Spacer(GlanceModifier.width(6.dp))
            }

            // Overflow "+" button to WorkspacesScreen (48dp x 48dp)
            Box(
                modifier = GlanceModifier
                    .size(48.dp)
                    .background(GlanceTheme.colors.surfaceVariant)
                    .cornerRadius(AgyaWidgetShapes.innerCardRadius)
                    .clickable(WidgetDeepLinkRouter.activityAction(context, "/workspaces")),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_add),
                    contentDescription = "Manage workspaces",
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                    modifier = GlanceModifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun WorkspacePill(
    name: String,
    isActive: Boolean,
    exists: Boolean,
    modifier: GlanceModifier,
    onClick: androidx.glance.action.Action
) {
    val bg = if (isActive) {
        GlanceTheme.colors.primaryContainer
    } else {
        GlanceTheme.colors.secondaryContainer
    }
    val fg = if (isActive) {
        GlanceTheme.colors.onPrimaryContainer
    } else {
        GlanceTheme.colors.onSecondaryContainer
    }

    Row(
        modifier = modifier
            .height(48.dp)
            .background(bg)
            .cornerRadius(AgyaWidgetShapes.innerCardRadius)
            .clickable(onClick)
            .padding(horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isActive || !exists) {
            Image(
                provider = ImageProvider(
                    if (!exists) R.drawable.ic_widget_error else R.drawable.ic_widget_check
                ),
                contentDescription = if (isActive) "Active workspace" else "Missing folder",
                colorFilter = ColorFilter.tint(
                    if (!exists) GlanceTheme.colors.error else fg
                ),
                modifier = GlanceModifier.size(14.dp)
            )
            Spacer(GlanceModifier.width(4.dp))
        }
        Text(
            text = name,
            style = AgyaWidgetTypography.labelMedium.copy(
                color = fg,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun DockUtilityPill(
    label: String,
    iconRes: Int,
    contentDesc: String,
    modifier: GlanceModifier,
    onClick: androidx.glance.action.Action
) {
    Row(
        modifier = modifier
            .height(48.dp)
            .background(GlanceTheme.colors.secondaryContainer)
            .cornerRadius(AgyaWidgetShapes.innerCardRadius)
            .clickable(onClick)
            .padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            provider = ImageProvider(iconRes),
            contentDescription = contentDesc,
            colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer),
            modifier = GlanceModifier.size(15.dp)
        )
        Spacer(GlanceModifier.width(4.dp))
        Text(
            text = label,
            style = AgyaWidgetTypography.labelMedium.copy(
                color = GlanceTheme.colors.onSecondaryContainer
            ),
            maxLines = 1
        )
    }
}
