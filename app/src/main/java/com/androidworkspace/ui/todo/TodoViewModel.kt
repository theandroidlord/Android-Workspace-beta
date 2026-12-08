package com.androidworkspace.ui.todo

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class TodoViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = TodoRepository.getInstance(application)

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedFilter = MutableStateFlow(TodoFilter.ALL)
    val selectedFilter: StateFlow<TodoFilter> = _selectedFilter.asStateFlow()

    private val _selectedCategory = MutableStateFlow<TodoCategory?>(null)
    val selectedCategory: StateFlow<TodoCategory?> = _selectedCategory.asStateFlow()

    private val _selectedSort = MutableStateFlow(TodoSort.SMART)
    val selectedSort: StateFlow<TodoSort> = _selectedSort.asStateFlow()

    val stats: StateFlow<TodoStats> = repository.items
        .map { list ->
            val now = System.currentTimeMillis()
            val activeItems = list.filterNot { it.isDone }
            TodoStats(
                total = list.size,
                active = activeItems.size,
                completed = list.count { it.isDone },
                highPriorityActive = activeItems.count {
                    it.priority == TodoPriority.HIGH || it.priority == TodoPriority.URGENT
                },
                overdueActive = activeItems.count { it.dueDateMillis != null && it.dueDateMillis < now }
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TodoStats())

    val filteredTodos: StateFlow<List<TodoItem>> = combine(
        repository.items,
        _searchQuery,
        _selectedFilter,
        _selectedCategory,
        _selectedSort
    ) { items, query, filter, category, sort ->
        filterAndSort(items, query, filter, category, sort)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setFilter(filter: TodoFilter) {
        _selectedFilter.value = filter
    }

    fun setCategory(category: TodoCategory?) {
        _selectedCategory.value = category
    }

    fun setSort(sort: TodoSort) {
        _selectedSort.value = sort
    }

    fun addTodo(
        title: String,
        notes: String = "",
        priority: TodoPriority = TodoPriority.MEDIUM,
        category: TodoCategory = TodoCategory.GENERAL,
        dueDateMillis: Long? = null,
        isPinned: Boolean = false,
        subtasks: List<TodoSubtask> = emptyList()
    ): TodoItem? = repository.addItem(
        title = title,
        notes = notes,
        priority = priority,
        category = category,
        dueDateMillis = dueDateMillis,
        isPinned = isPinned,
        subtasks = subtasks
    )

    fun updateTodo(item: TodoItem) = repository.updateItem(item)
    fun toggleDone(id: String) = repository.toggleDone(id)
    fun togglePin(id: String) = repository.togglePin(id)
    fun deleteTodo(id: String): TodoItem? = repository.deleteItem(id)
    fun restoreTodo(item: TodoItem) = repository.restoreItem(item)
    fun addSubtask(todoId: String, title: String) = repository.addSubtask(todoId, title)
    fun toggleSubtask(todoId: String, subtaskId: String) = repository.toggleSubtask(todoId, subtaskId)
    fun deleteSubtask(todoId: String, subtaskId: String) = repository.deleteSubtask(todoId, subtaskId)
    fun clearCompleted(): List<TodoItem> = repository.clearCompleted()

    companion object {
        internal fun filterAndSort(
            items: List<TodoItem>,
            query: String,
            filter: TodoFilter,
            category: TodoCategory?,
            sort: TodoSort
        ): List<TodoItem> {
            val trimmedQuery = query.trim().lowercase()
            val filtered = items.asSequence()
                .filter { item ->
                    when (filter) {
                        TodoFilter.ALL -> true
                        TodoFilter.ACTIVE -> !item.isDone
                        TodoFilter.PINNED -> item.isPinned
                        TodoFilter.HIGH_PRIORITY ->
                            !item.isDone && (item.priority == TodoPriority.HIGH || item.priority == TodoPriority.URGENT)
                        TodoFilter.COMPLETED -> item.isDone
                    }
                }
                .filter { item -> category == null || item.category == category }
                .filter { item ->
                    if (trimmedQuery.isEmpty()) {
                        true
                    } else {
                        item.title.lowercase().contains(trimmedQuery) ||
                            item.notes.lowercase().contains(trimmedQuery) ||
                            item.subtasks.any { it.title.lowercase().contains(trimmedQuery) }
                    }
                }

            val comparator: Comparator<TodoItem> = when (sort) {
                TodoSort.SMART -> compareBy<TodoItem>(
                    { it.isDone },
                    { !it.isPinned },
                    { -it.priority.weight },
                    { it.dueDateMillis ?: Long.MAX_VALUE },
                    { -it.createdAt }
                )
                TodoSort.PRIORITY -> compareBy<TodoItem>(
                    { it.isDone },
                    { -it.priority.weight },
                    { -it.createdAt }
                )
                TodoSort.DUE_DATE -> compareBy<TodoItem>(
                    { it.isDone },
                    { it.dueDateMillis ?: Long.MAX_VALUE },
                    { -it.priority.weight }
                )
                TodoSort.NEWEST -> compareByDescending { it.createdAt }
                TodoSort.TITLE -> compareBy<TodoItem>({ it.isDone }, { it.title.lowercase() })
            }

            return filtered.sortedWith(comparator).toList()
        }
    }
}
