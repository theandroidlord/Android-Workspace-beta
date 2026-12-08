package com.androidworkspace.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.Text
import com.androidworkspace.R
import com.androidworkspace.service.AppSettings
import com.androidworkspace.ui.todo.TodoItem
import com.androidworkspace.ui.todo.TodoPriority
import com.androidworkspace.ui.todo.TodoRepository
import com.androidworkspace.ui.todo.TodoSort
import com.androidworkspace.ui.todo.TodoViewModel

enum class TodoWidgetFilter(val label: String) {
    ACTIVE("Active"),
    PINNED("Pinned"),
    HIGH_PRIORITY("High");

    fun next(): TodoWidgetFilter = when (this) {
        ACTIVE -> PINNED
        PINNED -> HIGH_PRIORITY
        HIGH_PRIORITY -> ACTIVE
    }

    companion object {
        fun fromName(name: String?): TodoWidgetFilter =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: ACTIVE
    }
}

/**
 * Pure-Kotlin helper that scopes [items] to [activeWorkspace] (plus global items with
 * `workspacePath == null`), applies [filter], sorts by [TodoSort.SMART], and caps at [limit].
 */
fun selectWidgetTodos(
    items: List<TodoItem>,
    activeWorkspace: String?,
    filter: TodoWidgetFilter,
    limit: Int
): List<TodoItem> {
    if (limit <= 0) return emptyList()
    val scoped = if (activeWorkspace.isNullOrBlank()) {
        items
    } else {
        items.filter { it.workspacePath == null || it.workspacePath == activeWorkspace }
    }
    val filtered = scoped.filter { item ->
        when (filter) {
            TodoWidgetFilter.ACTIVE -> !item.isDone
            TodoWidgetFilter.PINNED -> !item.isDone && item.isPinned
            TodoWidgetFilter.HIGH_PRIORITY ->
                !item.isDone && (item.priority == TodoPriority.HIGH || item.priority == TodoPriority.URGENT)
        }
    }
    return TodoViewModel.filterAndSort(
        items = filtered,
        query = "",
        filter = com.androidworkspace.ui.todo.TodoFilter.ALL,
        category = null,
        sort = TodoSort.SMART
    ).take(limit)
}

class TodoGlanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodoGlanceWidget()
}

class TodoGlanceWidget : GlanceAppWidget() {

    companion object {
        private val SIZE_2X2 = DpSize(110.dp, 110.dp)
        private val SIZE_4X2 = DpSize(215.dp, 110.dp)
        private val SIZE_4X3 = DpSize(215.dp, 170.dp)

        internal val KEY_FILTER = stringPreferencesKey("todo_widget_filter")
        internal val PARAM_TODO_ID = ActionParameters.Key<String>("todo_id")
    }

    override val stateDefinition = PreferencesGlanceStateDefinition
    override val sizeMode = SizeMode.Responsive(setOf(SIZE_2X2, SIZE_4X2, SIZE_4X3))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appContext = context.applicationContext
        val repository = TodoRepository.getInstance(appContext)
        val appSettings = AppSettings.getInstance(appContext)

        provideContent {
            val allItems by repository.items.collectAsState()
            val activeWorkspace by appSettings.activeWorkspace.collectAsState()
            val prefs = currentState<Preferences>()
            val filter = TodoWidgetFilter.fromName(prefs[KEY_FILTER])

            AgyaWidgetTheme {
                TodoWidgetContent(
                    context = appContext,
                    allItems = allItems,
                    activeWorkspace = activeWorkspace,
                    filter = filter
                )
            }
        }
    }
}

class ToggleTodoDoneActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val todoId = parameters[TodoGlanceWidget.PARAM_TODO_ID] ?: return
        val appContext = context.applicationContext
        TodoRepository.getInstance(appContext).toggleDone(todoId)
        TodoGlanceWidget().updateAll(appContext)
    }
}

class CycleTodoFilterActionCallback : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
            val current = TodoWidgetFilter.fromName(prefs[TodoGlanceWidget.KEY_FILTER])
            prefs.toMutablePreferences().apply {
                this[TodoGlanceWidget.KEY_FILTER] = current.next().name
            }
        }
        TodoGlanceWidget().update(context, glanceId)
    }
}

@Composable
private fun TodoWidgetContent(
    context: Context,
    allItems: List<TodoItem>,
    activeWorkspace: String?,
    filter: TodoWidgetFilter
) {
    val size = LocalSize.current
    val isCompact2x2 = size.width < 215.dp
    val maxItems = when {
        size.height >= 170.dp -> 5
        size.width >= 215.dp -> 3
        else -> 2
    }

    val matchingAll = selectWidgetTodos(
        items = allItems,
        activeWorkspace = activeWorkspace,
        filter = filter,
        limit = Int.MAX_VALUE
    )
    val visibleItems = matchingAll.take(maxItems)
    val remainingCount = (matchingAll.size - visibleItems.size).coerceAtLeast(0)

    val openTodoAction = WidgetDeepLinkRouter.activityAction(context, "/todo")
    val newTodoAction = WidgetDeepLinkRouter.activityAction(context, "/todo?new=true")

    Column(
        modifier = GlanceModifier.agyaWidgetRoot(
            padding = if (isCompact2x2) AgyaWidgetSpacing.outerPaddingCompact else AgyaWidgetSpacing.outerPaddingStandard
        )
    ) {
        TodoWidgetHeader(
            isCompact2x2 = isCompact2x2,
            filter = filter,
            onOpenTodo = openTodoAction,
            onAddTask = newTodoAction
        )

        Spacer(GlanceModifier.height(AgyaWidgetSpacing.sectionGap))

        if (visibleItems.isEmpty()) {
            TodoWidgetEmptyState(
                filter = filter,
                onAddTask = newTodoAction,
                modifier = GlanceModifier.fillMaxWidth().defaultWeight()
            )
        } else {
            Column(
                modifier = GlanceModifier.fillMaxWidth().defaultWeight()
            ) {
                visibleItems.forEachIndexed { index, item ->
                    TodoWidgetItemRow(
                        item = item,
                        onOpenTodo = openTodoAction
                    )
                    if (index < visibleItems.lastIndex) {
                        Spacer(GlanceModifier.height(4.dp))
                    }
                }
            }

            if (remainingCount > 0) {
                Spacer(GlanceModifier.height(4.dp))
                Box(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .clickable(openTodoAction)
                        .padding(vertical = 2.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        text = "+$remainingCount more",
                        style = AgyaWidgetTypography.labelSmall.copy(
                            color = GlanceTheme.colors.primary
                        ),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun TodoWidgetHeader(
    isCompact2x2: Boolean,
    filter: TodoWidgetFilter,
    onOpenTodo: androidx.glance.action.Action,
    onAddTask: androidx.glance.action.Action
) {
    val primaryColors = AgyaWidgetColors.primary()
    val neutralColors = AgyaWidgetColors.neutral()

    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!isCompact2x2) {
            WorkSpaceSquircleLogo(
                size = 22.dp,
                contentDescription = "Android WorkSpace",
                modifier = GlanceModifier.clickable(onOpenTodo)
            )
            Spacer(GlanceModifier.width(AgyaWidgetSpacing.inlineGap))
        }

        Text(
            text = "To-Do",
            style = AgyaWidgetTypography.titleSmall.copy(
                color = GlanceTheme.colors.onSurface
            ),
            maxLines = 1,
            modifier = GlanceModifier
                .defaultWeight()
                .clickable(onOpenTodo)
        )

        Spacer(GlanceModifier.width(AgyaWidgetSpacing.inlineGap))

        Box(
            modifier = GlanceModifier
                .background(neutralColors.container)
                .cornerRadius(AgyaWidgetShapes.pillRadius)
                .clickable(actionRunCallback<CycleTodoFilterActionCallback>())
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .semantics { contentDescription = "Filter: ${filter.label}. Tap to cycle." },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = filter.label,
                style = AgyaWidgetTypography.labelSmall.copy(
                    color = neutralColors.onContainer
                ),
                maxLines = 1
            )
        }

        Spacer(GlanceModifier.width(4.dp))

        Box(
            modifier = GlanceModifier
                .size(26.dp)
                .background(primaryColors.container)
                .cornerRadius(AgyaWidgetShapes.pillRadius)
                .clickable(onAddTask)
                .semantics { contentDescription = "Add new task" },
            contentAlignment = Alignment.Center
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_add),
                contentDescription = null,
                colorFilter = ColorFilter.tint(primaryColors.onContainer),
                modifier = GlanceModifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun TodoWidgetItemRow(
    item: TodoItem,
    onOpenTodo: androidx.glance.action.Action
) {
    val toggleAction = actionRunCallback<ToggleTodoDoneActionCallback>(
        actionParametersOf(TodoGlanceWidget.PARAM_TODO_ID to item.id)
    )
    val accentColor = when (item.priority) {
        TodoPriority.URGENT -> AgyaWidgetColors.error().accent
        TodoPriority.HIGH -> AgyaWidgetColors.warning.accent
        else -> GlanceTheme.colors.onSurfaceVariant
    }

    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(GlanceTheme.colors.secondaryContainer)
            .cornerRadius(AgyaWidgetShapes.compactTileRadius)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = GlanceModifier
                .size(24.dp)
                .clickable(toggleAction)
                .semantics { contentDescription = "Mark ${item.title} done" },
            contentAlignment = Alignment.Center
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_checkbox_unchecked),
                contentDescription = null,
                colorFilter = ColorFilter.tint(accentColor),
                modifier = GlanceModifier.size(18.dp)
            )
        }

        Spacer(GlanceModifier.width(6.dp))

        Text(
            text = item.title,
            style = AgyaWidgetTypography.bodySmall.copy(
                color = GlanceTheme.colors.onSecondaryContainer
            ),
            maxLines = 1,
            modifier = GlanceModifier
                .defaultWeight()
                .clickable(onOpenTodo)
        )

        if (item.isPinned) {
            Spacer(GlanceModifier.width(4.dp))
            Image(
                provider = ImageProvider(R.drawable.ic_widget_pin),
                contentDescription = "Pinned",
                colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                modifier = GlanceModifier.size(12.dp)
            )
        }
    }
}

@Composable
private fun TodoWidgetEmptyState(
    filter: TodoWidgetFilter,
    onAddTask: androidx.glance.action.Action,
    modifier: GlanceModifier = GlanceModifier
) {
    val emptyMessage = when (filter) {
        TodoWidgetFilter.ACTIVE -> "No active tasks"
        TodoWidgetFilter.PINNED -> "No pinned tasks"
        TodoWidgetFilter.HIGH_PRIORITY -> "No high priority tasks"
    }
    val primaryColors = AgyaWidgetColors.primary()

    Column(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = emptyMessage,
            style = AgyaWidgetTypography.bodySmall.copy(
                color = GlanceTheme.colors.onSurfaceVariant
            ),
            maxLines = 1
        )
        Spacer(GlanceModifier.height(8.dp))
        Box(
            modifier = GlanceModifier
                .background(primaryColors.container)
                .cornerRadius(AgyaWidgetShapes.pillRadius)
                .clickable(onAddTask)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Add task",
                style = AgyaWidgetTypography.labelSmall.copy(
                    color = primaryColors.onContainer
                ),
                maxLines = 1
            )
        }
    }
}
