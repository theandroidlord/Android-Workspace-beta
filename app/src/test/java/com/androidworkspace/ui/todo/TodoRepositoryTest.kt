package com.androidworkspace.ui.todo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    @Test
    fun workspacePathPersistenceAndLegacyJsonFallback() {
        val file = tempFolder.newFile("legacy_todos.json")
        file.writeText(
            """
            [
              {
                "id": "legacy-1",
                "title": "Legacy first",
                "notes": "",
                "isDone": false,
                "isPinned": false,
                "priority": "MEDIUM",
                "category": "GENERAL",
                "dueDateMillis": null,
                "createdAt": 100,
                "updatedAt": 100,
                "subtasks": []
              },
              {
                "id": "legacy-2",
                "title": "Legacy second",
                "notes": "",
                "isDone": false,
                "isPinned": false,
                "priority": "HIGH",
                "category": "CODING",
                "dueDateMillis": null,
                "createdAt": 200,
                "updatedAt": 200,
                "subtasks": []
              }
            ]
            """.trimIndent()
        )

        val repo = TodoRepository(file)
        assertEquals(2, repo.items.value.size)
        assertNull(repo.items.value[0].workspacePath)
        assertEquals(0, repo.items.value[0].orderIndex)
        assertNull(repo.items.value[1].workspacePath)
        assertEquals(1, repo.items.value[1].orderIndex)

        val scoped = repo.addItem(
            title = "Scoped task",
            workspacePath = "  /data/project-a  "
        )
        assertNotNull(scoped)
        assertEquals("/data/project-a", scoped!!.workspacePath)
        assertEquals(-1, scoped.orderIndex)

        val reloaded = TodoRepository(file)
        val reloadedScoped = reloaded.items.value.first { it.id == scoped.id }
        assertEquals("/data/project-a", reloadedScoped.workspacePath)
        assertEquals(-1, reloadedScoped.orderIndex)
    }

    @Test
    fun swapOrder_handlesDistinctAndEqualOrderIndicesDeterministically() {
        val file = tempFolder.newFile("order_todos.json")
        file.delete()

        val repo = TodoRepository(file)
        val first = repo.addItem("First")!!
        val second = repo.addItem("Second")!!
        // Second was added after first, so second.orderIndex == -2 < first.orderIndex == -1
        val initialSorted = TodoViewModel.filterAndSort(
            items = repo.items.value,
            query = "",
            filter = TodoFilter.ALL,
            category = null,
            sort = TodoSort.MANUAL
        )
        assertEquals(listOf(second.id, first.id), initialSorted.map { it.id })

        repo.swapOrder(first.id, second.id)
        val swappedSorted = TodoViewModel.filterAndSort(
            items = repo.items.value,
            query = "",
            filter = TodoFilter.ALL,
            category = null,
            sort = TodoSort.MANUAL
        )
        assertEquals(listOf(first.id, second.id), swappedSorted.map { it.id })

        // Test equal orderIndex collision fallback
        val collidingFile = tempFolder.newFile("colliding_order.json")
        collidingFile.writeText(
            TodoRepository.encodeJson(
                listOf(
                    TodoItem(id = "a", title = "A", orderIndex = 0, createdAt = 200L),
                    TodoItem(id = "b", title = "B", orderIndex = 0, createdAt = 100L)
                )
            )
        )
        val collidingRepo = TodoRepository(collidingFile)
        collidingRepo.swapOrder("a", "b")
        val afterCollisionSwap = TodoViewModel.filterAndSort(
            items = collidingRepo.items.value,
            query = "",
            filter = TodoFilter.ALL,
            category = null,
            sort = TodoSort.MANUAL
        )
        assertEquals(listOf("b", "a"), afterCollisionSwap.map { it.id })
    }

    @Test
    fun batchOperationsAndScopeAwareClearCompleted() {
        val file = tempFolder.newFile("batch_todos.json")
        file.delete()

        val repo = TodoRepository(file)
        val wsA = repo.addItem("Task A", workspacePath = "/ws/a")!!
        val wsB = repo.addItem("Task B", workspacePath = "/ws/b")!!
        val global = repo.addItem("Global", workspacePath = null)!!

        val ids = setOf(wsA.id, wsB.id)
        repo.batchSetDone(ids, true)
        repo.batchSetPinned(setOf(wsA.id, global.id), true)

        assertTrue(repo.items.value.first { it.id == wsA.id }.isDone)
        assertTrue(repo.items.value.first { it.id == wsB.id }.isDone)
        assertFalse(repo.items.value.first { it.id == global.id }.isDone)
        assertTrue(repo.items.value.first { it.id == wsA.id }.isPinned)
        assertTrue(repo.items.value.first { it.id == global.id }.isPinned)

        // Clear completed only in /ws/a scope (should remove wsA, keep wsB)
        val clearedInA = repo.clearCompleted(workspacePath = "/ws/a", includeAllWorkspaces = false)
        assertEquals(listOf(wsA.id), clearedInA.map { it.id })
        assertTrue(repo.items.value.any { it.id == wsB.id })

        // Batch delete & restoreItems
        val deleted = repo.batchDelete(setOf(wsB.id, global.id))
        assertEquals(2, deleted.size)
        assertTrue(repo.items.value.isEmpty())

        repo.restoreItems(deleted)
        assertEquals(2, repo.items.value.size)
    }

    @Test
    fun markDoneIsIdempotent() {
        val file = tempFolder.newFile("mark_done_todos.json")
        file.delete()

        val repo = TodoRepository(file)
        val item = repo.addItem("Run tests")!!
        assertFalse(repo.items.value.first().isDone)

        repo.markDone(item.id)
        val afterFirstMark = repo.items.value.first()
        assertTrue(afterFirstMark.isDone)

        // Calling markDone again should be a no-op
        repo.markDone(item.id)
        val afterSecondMark = repo.items.value.first()
        assertTrue(afterSecondMark.isDone)
        assertEquals(afterFirstMark.updatedAt, afterSecondMark.updatedAt)

        // Unknown ID should also be safe
        repo.markDone("non-existent-id")
        assertEquals(1, repo.items.value.size)
    }
}
