package com.androidworkspace.ui.todo

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Thread-safe, atomic JSON-backed repository for [TodoItem] persistence.
 */
class TodoRepository(private val storageFile: File) {

    private val lock = Any()
    private val _items = MutableStateFlow(loadFromDisk())
    val items: StateFlow<List<TodoItem>> = _items.asStateFlow()

    fun addItem(
        title: String,
        notes: String = "",
        priority: TodoPriority = TodoPriority.MEDIUM,
        category: TodoCategory = TodoCategory.GENERAL,
        dueDateMillis: Long? = null,
        isPinned: Boolean = false,
        subtasks: List<TodoSubtask> = emptyList()
    ): TodoItem? {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return null
        val now = System.currentTimeMillis()
        val item = TodoItem(
            id = UUID.randomUUID().toString(),
            title = cleanTitle,
            notes = notes.trim(),
            isDone = false,
            isPinned = isPinned,
            priority = priority,
            category = category,
            dueDateMillis = dueDateMillis,
            subtasks = subtasks.filter { it.title.isNotBlank() },
            createdAt = now,
            updatedAt = now
        )
        mutate { listOf(item) + it }
        return item
    }

    fun updateItem(updated: TodoItem) {
        val cleanTitle = updated.title.trim()
        if (cleanTitle.isEmpty()) return
        val normalized = updated.copy(
            title = cleanTitle,
            notes = updated.notes.trim(),
            subtasks = updated.subtasks.filter { it.title.isNotBlank() },
            updatedAt = System.currentTimeMillis()
        )
        mutate { current ->
            current.map { if (it.id == normalized.id) normalized else it }
        }
    }

    fun toggleDone(id: String) {
        mutate { current ->
            val now = System.currentTimeMillis()
            current.map { item ->
                if (item.id == id) item.copy(isDone = !item.isDone, updatedAt = now) else item
            }
        }
    }

    fun togglePin(id: String) {
        mutate { current ->
            val now = System.currentTimeMillis()
            current.map { item ->
                if (item.id == id) item.copy(isPinned = !item.isPinned, updatedAt = now) else item
            }
        }
    }

    fun deleteItem(id: String): TodoItem? {
        var removed: TodoItem? = null
        mutate { current ->
            removed = current.firstOrNull { it.id == id }
            current.filterNot { it.id == id }
        }
        return removed
    }

    fun restoreItem(item: TodoItem) {
        mutate { current ->
            if (current.any { it.id == item.id }) current else listOf(item) + current
        }
    }

    fun addSubtask(todoId: String, title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        val subtask = TodoSubtask(id = UUID.randomUUID().toString(), title = clean, isDone = false)
        mutate { current ->
            val now = System.currentTimeMillis()
            current.map { item ->
                if (item.id == todoId) {
                    item.copy(subtasks = item.subtasks + subtask, updatedAt = now)
                } else {
                    item
                }
            }
        }
    }

    fun toggleSubtask(todoId: String, subtaskId: String) {
        mutate { current ->
            val now = System.currentTimeMillis()
            current.map { item ->
                if (item.id == todoId) {
                    item.copy(
                        subtasks = item.subtasks.map { sub ->
                            if (sub.id == subtaskId) sub.copy(isDone = !sub.isDone) else sub
                        },
                        updatedAt = now
                    )
                } else {
                    item
                }
            }
        }
    }

    fun deleteSubtask(todoId: String, subtaskId: String) {
        mutate { current ->
            val now = System.currentTimeMillis()
            current.map { item ->
                if (item.id == todoId) {
                    item.copy(
                        subtasks = item.subtasks.filterNot { it.id == subtaskId },
                        updatedAt = now
                    )
                } else {
                    item
                }
            }
        }
    }

    fun clearCompleted(): List<TodoItem> {
        var removed: List<TodoItem> = emptyList()
        mutate { current ->
            removed = current.filter { it.isDone }
            current.filterNot { it.isDone }
        }
        return removed
    }

    private inline fun mutate(transform: (List<TodoItem>) -> List<TodoItem>) {
        synchronized(lock) {
            val next = transform(_items.value)
            _items.value = next
            saveToDisk(next)
        }
    }

    private fun loadFromDisk(): List<TodoItem> {
        if (!storageFile.exists()) return emptyList()
        return try {
            val raw = storageFile.readText()
            if (raw.isBlank()) return emptyList()
            decodeJson(raw)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveToDisk(list: List<TodoItem>) {
        try {
            storageFile.parentFile?.mkdirs()
            val tmp = File(storageFile.parentFile, "${storageFile.name}.tmp")
            tmp.writeText(encodeJson(list))
            if (!tmp.renameTo(storageFile)) {
                storageFile.writeText(encodeJson(list))
                tmp.delete()
            }
        } catch (_: Exception) {
            // Keep in-memory state if disk write fails
        }
    }

    companion object {
        private const val FILE_NAME = "agya_todos.json"

        @Volatile
        private var INSTANCE: TodoRepository? = null

        fun getInstance(context: Context): TodoRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: TodoRepository(
                    File(context.applicationContext.filesDir, FILE_NAME)
                ).also { INSTANCE = it }
            }
        }

        internal fun encodeJson(items: List<TodoItem>): String {
            val array = JSONArray()
            items.forEach { item ->
                val obj = JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("notes", item.notes)
                    put("isDone", item.isDone)
                    put("isPinned", item.isPinned)
                    put("priority", item.priority.name)
                    put("category", item.category.name)
                    if (item.dueDateMillis != null) {
                        put("dueDateMillis", item.dueDateMillis)
                    } else {
                        put("dueDateMillis", JSONObject.NULL)
                    }
                    put("createdAt", item.createdAt)
                    put("updatedAt", item.updatedAt)
                    val subArray = JSONArray()
                    item.subtasks.forEach { sub ->
                        subArray.put(
                            JSONObject().apply {
                                put("id", sub.id)
                                put("title", sub.title)
                                put("isDone", sub.isDone)
                            }
                        )
                    }
                    put("subtasks", subArray)
                }
                array.put(obj)
            }
            return array.toString()
        }

        internal fun decodeJson(raw: String): List<TodoItem> {
            val array = JSONArray(raw)
            val result = ArrayList<TodoItem>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
                val title = obj.optString("title").trim()
                if (title.isEmpty()) continue
                val subArray = obj.optJSONArray("subtasks")
                val subtasks = mutableListOf<TodoSubtask>()
                if (subArray != null) {
                    for (j in 0 until subArray.length()) {
                        val subObj = subArray.optJSONObject(j) ?: continue
                        val subTitle = subObj.optString("title").trim()
                        if (subTitle.isNotEmpty()) {
                            subtasks.add(
                                TodoSubtask(
                                    id = subObj.optString("id").takeIf { it.isNotBlank() }
                                        ?: UUID.randomUUID().toString(),
                                    title = subTitle,
                                    isDone = subObj.optBoolean("isDone", false)
                                )
                            )
                        }
                    }
                }
                val due = if (obj.isNull("dueDateMillis")) null else obj.optLong("dueDateMillis", 0L).takeIf { it > 0L }
                result.add(
                    TodoItem(
                        id = id,
                        title = title,
                        notes = obj.optString("notes", ""),
                        isDone = obj.optBoolean("isDone", false),
                        isPinned = obj.optBoolean("isPinned", false),
                        priority = TodoPriority.fromName(obj.optString("priority")),
                        category = TodoCategory.fromName(obj.optString("category")),
                        dueDateMillis = due,
                        subtasks = subtasks,
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
                    )
                )
            }
            return result
        }
    }
}
