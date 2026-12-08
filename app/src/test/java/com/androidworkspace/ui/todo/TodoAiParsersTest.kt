package com.androidworkspace.ui.todo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TodoAiParsersTest {

    @Test
    fun parseExtractedTodosParsesCodeFencedJsonArray() {
        val raw = """
            Here are the tasks I found:
            ```json
            [
              {
                "title": "Fix null check in StreamJsonManager",
                "notes": "Guard activeLinkedTodo before emitting",
                "priority": "HIGH",
                "category": "BUGFIX"
              },
              {
                "title": "Add unit tests for TodoAiParsers",
                "priority": "MEDIUM",
                "category": "CODING"
              }
            ]
            ```
        """.trimIndent()

        val result = TodoAiParsers.parseExtractedTodos(raw)
        assertEquals(2, result.size)
        assertEquals("Fix null check in StreamJsonManager", result[0].title)
        assertEquals("Guard activeLinkedTodo before emitting", result[0].notes)
        assertEquals(TodoPriority.HIGH, result[0].priority)
        assertEquals(TodoCategory.BUGFIX, result[0].category)
        assertEquals("Add unit tests for TodoAiParsers", result[1].title)
        assertEquals(TodoPriority.MEDIUM, result[1].priority)
        assertEquals(TodoCategory.CODING, result[1].category)
    }

    @Test
    fun parseExtractedTodosFallsBackToBulletAndNumberedLines() {
        val raw = """
            Sure, here are the follow-ups:
            - Refactor WorkspaceManager scanner
            2. Update README with Wave 2 features
            - [ ] Verify CI build passes
            - Refactor WorkspaceManager scanner
        """.trimIndent()

        val result = TodoAiParsers.parseExtractedTodos(raw)
        assertEquals(3, result.size)
        assertEquals("Refactor WorkspaceManager scanner", result[0].title)
        assertEquals("Update README with Wave 2 features", result[1].title)
        assertEquals("Verify CI build passes", result[2].title)
    }

    @Test
    fun parseExtractedTodosReturnsEmptyForBlankInput() {
        assertTrue(TodoAiParsers.parseExtractedTodos("   \n  ").isEmpty())
    }

    @Test
    fun parseBreakdownResultParsesJsonAndCapsAtSevenSubtasks() {
        val raw = """
            ```json
            {
              "subtasks": [
                "Step 1",
                "Step 2",
                "Step 3",
                "Step 4",
                "Step 5",
                "Step 6",
                "Step 7",
                "Step 8",
                "Step 2"
              ],
              "priority": "URGENT",
              "category": "BUGFIX"
            }
            ```
        """.trimIndent()

        val result = TodoAiParsers.parseBreakdownResult(raw)
        assertEquals(7, result.subtasks.size)
        assertEquals("Step 1", result.subtasks.first())
        assertEquals("Step 7", result.subtasks.last())
        assertEquals(TodoPriority.URGENT, result.suggestedPriority)
        assertEquals(TodoCategory.BUGFIX, result.suggestedCategory)
    }

    @Test
    fun parseBreakdownResultFallsBackToBulletsWithoutOptionalFields() {
        val raw = """
            1. Reproduce crash in terminal
            2. Add ANSI stripper
            3. Write unit tests
        """.trimIndent()

        val result = TodoAiParsers.parseBreakdownResult(raw)
        assertEquals(listOf("Reproduce crash in terminal", "Add ANSI stripper", "Write unit tests"), result.subtasks)
        assertNull(result.suggestedPriority)
        assertNull(result.suggestedCategory)
    }

    @Test
    fun deriveTodoTitleFromMessageStripsMarkdownAndCapsAt80Chars() {
        val md = "\n\n### **Fix `StreamJsonManager` race condition** when draining queued prompts in Wave 2 implementation\nMore details below."
        val title = TodoAiParsers.deriveTodoTitleFromMessage(md)
        assertTrue(title.length <= 80)
        assertTrue(title.startsWith("Fix StreamJsonManager race condition"))
        assertTrue(title.endsWith("..."))
    }

    @Test
    fun deriveTodoTitleFromMessageHandlesEmptyContent() {
        assertEquals("Follow-up task", TodoAiParsers.deriveTodoTitleFromMessage("   \n```kotlin\n"))
    }

    @Test
    fun formatTodoExecutionPromptIncludesUncheckedSubtasksOnly() {
        val item = TodoItem(
            id = "t1",
            title = "Ship Wave 2",
            notes = "Check all screens",
            workspacePath = "/data/project",
            subtasks = listOf(
                TodoSubtask(id = "s1", title = "Already done", isDone = true),
                TodoSubtask(id = "s2", title = "Run unit tests", isDone = false)
            )
        )
        val prompt = TodoAiParsers.formatTodoExecutionPrompt(item)
        assertTrue(prompt.contains("Execute this task: Ship Wave 2"))
        assertTrue(prompt.contains("Workspace: /data/project"))
        assertTrue(prompt.contains("Notes:\nCheck all screens"))
        assertTrue(prompt.contains("- [ ] Run unit tests"))
        assertTrue(!prompt.contains("Already done"))
    }
}
