package com.androidworkspace.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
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
    val isTall4x3 = size.height >= 170.dp
    val maxItems = if (isTall4x3) 4 else 2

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
            padding = if (isTall4x3) AgyaWidgetSpacing.outerPaddingStandard else AgyaWidgetSpacing.outerPaddingCompact
        )
    ) {
        TodoWidgetHeader(
            isCompact2x2 = isCompact2x2,
            isTall4x3 = isTall4x3,
            filter = filter,
            onOpenTodo = openTodoAction,
            onAddTask = newTodoAction
        )

        Spacer(GlanceModifier.height(if (isTall4x3) 6.dp else 4.dp))

        if (visibleItems.isEmpty()) {
            TodoWidgetEmptyState(
                isCompact2x2 = isCompact2x2,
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
                        isCompact2x2 = isCompact2x2,
                        onOpenTodo = openTodoAction
                    )
                    if (index < visibleItems.lastIndex) {
                        Spacer(GlanceModifier.height(if (isCompact2x2) 3.dp else 2.dp))
                    }
                }
            }

            if (remainingCount > 0) {
                Spacer(GlanceModifier.height(2.dp))
                Box(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .clickable(openTodoAction),
                    contentAlignment = Alignment.CenterStart
                ) {
                    WidgetProductSansText(
                        text = "+$remainingCount more",
                        fontSizeSp = when {
                            isCompact2x2 -> 10.5f
                            isTall4x3 -> 11.5f
                            else -> 11f
                        },
                        color = GlanceTheme.colors.primary,
                        maxWidthDp = if (isCompact2x2) 88f else 160f
                    )
                }
            }
        }
    }
}

@Composable
private fun TodoWidgetHeader(
    isCompact2x2: Boolean,
    isTall4x3: Boolean,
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
        WorkSpaceSquircleLogo(
            size = when {
                isCompact2x2 -> 20.dp
                isTall4x3 -> 26.dp
                else -> 24.dp
            },
            contentDescription = "Android WorkSpace",
            modifier = GlanceModifier.clickable(onOpenTodo)
        )

        if (!isCompact2x2) {
            Spacer(GlanceModifier.width(if (isTall4x3) 8.dp else 6.dp))
            Box(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(onOpenTodo),
                contentAlignment = Alignment.CenterStart
            ) {
                WidgetProductSansText(
                    text = "To-Do",
                    fontSizeSp = if (isTall4x3) 16f else 15f,
                    color = GlanceTheme.colors.onSurface,
                    maxWidthDp = if (isTall4x3) 72f else 64f
                )
            }
            Spacer(GlanceModifier.width(if (isTall4x3) 8.dp else 6.dp))
        } else {
            Spacer(GlanceModifier.width(4.dp))
        }

        Box(
            modifier = if (isCompact2x2) GlanceModifier.defaultWeight() else GlanceModifier,
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = GlanceModifier
                    .background(neutralColors.container)
                    .cornerRadius(AgyaWidgetShapes.pillRadius)
                    .clickable(actionRunCallback<CycleTodoFilterActionCallback>())
                    .padding(
                        horizontal = if (isCompact2x2) 6.dp else 8.dp,
                        vertical = if (isCompact2x2) 2.dp else 3.dp
                    )
                    .semantics { contentDescription = "Filter: ${filter.label}. Tap to cycle." },
                contentAlignment = Alignment.Center
            ) {
                WidgetProductSansText(
                    text = filter.label,
                    fontSizeSp = when {
                        isCompact2x2 -> 10.5f
                        isTall4x3 -> 12f
                        else -> 11.5f
                    },
                    color = neutralColors.onContainer,
                    contentAlignment = Alignment.Center,
                    contentDescription = null,
                    maxWidthDp = if (isCompact2x2) 36f else 52f
                )
            }
        }

        Spacer(GlanceModifier.width(if (isCompact2x2) 4.dp else 6.dp))

        Box(
            modifier = GlanceModifier
                .size(
                    when {
                        isCompact2x2 -> 22.dp
                        isTall4x3 -> 28.dp
                        else -> 26.dp
                    }
                )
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
                modifier = GlanceModifier.size(if (isCompact2x2) 13.dp else 15.dp)
            )
        }
    }
}

@Composable
private fun TodoWidgetItemRow(
    item: TodoItem,
    isCompact2x2: Boolean,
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
            .padding(
                horizontal = if (isCompact2x2) 6.dp else 8.dp,
                vertical = if (isCompact2x2) 2.dp else 1.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = GlanceModifier
                .size(19.dp)
                .clickable(toggleAction)
                .semantics { contentDescription = "Mark ${item.title} done" },
            contentAlignment = Alignment.Center
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_checkbox_unchecked),
                contentDescription = null,
                colorFilter = ColorFilter.tint(accentColor),
                modifier = GlanceModifier.size(16.dp)
            )
        }

        Spacer(GlanceModifier.width(if (isCompact2x2) 4.dp else 6.dp))

        Text(
            text = item.title,
            style = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Medium,
                fontSize = if (isCompact2x2) 12.sp else 13.sp,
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
                modifier = GlanceModifier.size(if (isCompact2x2) 11.dp else 12.dp)
            )
        }
    }
}

@Composable
private fun TodoWidgetEmptyState(
    isCompact2x2: Boolean,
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
    val textSize = if (isCompact2x2) 12f else 13f

    Column(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        WidgetProductSansText(
            text = emptyMessage,
            fontSizeSp = textSize,
            color = GlanceTheme.colors.onSurfaceVariant,
            contentAlignment = Alignment.Center,
            maxWidthDp = if (isCompact2x2) 92f else 175f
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
            WidgetProductSansText(
                text = "Add task",
                fontSizeSp = textSize,
                color = primaryColors.onContainer,
                contentAlignment = Alignment.Center,
                maxWidthDp = 80f
            )
        }
    }
}
