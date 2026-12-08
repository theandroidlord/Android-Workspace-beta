package com.androidworkspace.ui.todo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TodoRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun addTogglePinSubtasksAndPersistAcrossReload() {
        val file = tempFolder.newFile("todos.json")
        file.delete()

        val repo = TodoRepository(file)
        val created = repo.addItem(
            title = "Ship MD3 To-Do List",
            notes = "Right above Terminal",
            priority = TodoPriority.HIGH,
            category = TodoCategory.CODING,
            isPinned = true
        )
        assertNotNull(created)
        val id = created!!.id
        repo.addSubtask(id, "Wire drawer entry")
        val subId = repo.items.value.first().subtasks.first().id
        repo.toggleSubtask(id, subId)
        repo.toggleDone(id)

        val reloaded = TodoRepository(file)
        assertEquals(1, reloaded.items.value.size)
        val item = reloaded.items.value.first()
        assertEquals("Ship MD3 To-Do List", item.title)
        assertEquals(TodoPriority.HIGH, item.priority)
        assertEquals(TodoCategory.CODING, item.category)
        assertTrue(item.isPinned)
        assertTrue(item.isDone)
        assertEquals(1, item.subtasks.size)
        assertTrue(item.subtasks.first().isDone)
    }

    @Test
    fun filterAndSort_ordersPinnedAndPriorityBeforeCompleted() {
        val low = TodoItem(id = "1", title = "Low", priority = TodoPriority.LOW, createdAt = 1L)
        val urgent = TodoItem(id = "2", title = "Urgent", priority = TodoPriority.URGENT, createdAt = 2L)
        val pinned = TodoItem(id = "3", title = "Pinned", priority = TodoPriority.LOW, isPinned = true, createdAt = 3L)
        val done = TodoItem(id = "4", title = "Done", priority = TodoPriority.URGENT, isDone = true, createdAt = 4L)

        val sorted = TodoViewModel.filterAndSort(
            items = listOf(low, done, urgent, pinned),
            query = "",
            filter = TodoFilter.ALL,
            category = null,
            sort = TodoSort.SMART
        )

        assertEquals(listOf("3", "2", "1", "4"), sorted.map { it.id })

        val activeOnly = TodoViewModel.filterAndSort(
            items = listOf(low, done, urgent, pinned),
            query = "urg",
            filter = TodoFilter.ACTIVE,
            category = null,
            sort = TodoSort.SMART
        )
        assertEquals(listOf("2"), activeOnly.map { it.id })
        assertFalse(activeOnly.first().isDone)
    }
}
