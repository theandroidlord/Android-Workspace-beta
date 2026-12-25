package com.androidworkspace.ui.editor

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.androidworkspace.model.WorkspaceFileItem
import com.androidworkspace.ui.workspaces.CodeEditorHistory
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorTabTest {

    private fun sampleTab(
        savedContent: String = "const x = 1;",
        currentText: String = savedContent,
        isBinary: Boolean = false,
        isTruncated: Boolean = false,
        error: String? = null
    ): EditorTab = EditorTab(
        id = "/ws/App.jsx",
        workspacePath = "/ws",
        fileItem = WorkspaceFileItem(
            name = "App.jsx",
            path = "/ws/App.jsx",
            isDirectory = false,
            extension = "jsx"
        ),
        savedContent = savedContent,
        value = TextFieldValue(currentText, TextRange(0)),
        history = CodeEditorHistory(savedContent, initialSelection = TextRange(0)),
        isBinary = isBinary,
        isTruncated = isTruncated,
        error = error
    )

    @Test
    fun isDirty_isTrueOnlyWhenReadableEditableAndModified() {
        assertFalse(sampleTab().isDirty)
        assertTrue(sampleTab(currentText = "const x = 2;").isDirty)
        assertFalse(sampleTab(currentText = "const x = 2;", isBinary = true).isDirty)
        assertFalse(sampleTab(currentText = "const x = 2;", isTruncated = true).isDirty)
        assertFalse(sampleTab(currentText = "const x = 2;", error = "Read error").isDirty)
    }

    @Test
    fun canUndoAndCanRedo_reflectHistoryState() {
        val tab = sampleTab()
        assertFalse(tab.canUndo)
        assertFalse(tab.canRedo)

        tab.history.record(TextFieldValue("const x = 2;", TextRange(12)), forceSnapshot = true)
        assertTrue(tab.canUndo)
        assertFalse(tab.canRedo)

        tab.history.undo(TextFieldValue("const x = 2;", TextRange(12)))
        assertFalse(tab.canUndo)
        assertTrue(tab.canRedo)
    }
}
