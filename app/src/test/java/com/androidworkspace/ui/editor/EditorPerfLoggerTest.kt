package com.androidworkspace.ui.editor

import android.content.Context
import android.content.ContextWrapper
import com.androidworkspace.service.ChatLogger
import com.androidworkspace.service.LogLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class EditorPerfLoggerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun formatMemDelta_formatsHeapAndGcDeltas() {
        val before = EditorPerfLogger.RuntimeMemSnapshot(
            usedHeapMb = 42.0,
            maxHeapMb = 512.0,
            nativeHeapMb = 18.0,
            gcCount = 10L,
            gcTimeMs = 45L,
            blockingGcCount = 1L,
            blockingGcTimeMs = 12L,
            bytesAllocated = 10L * 1024L * 1024L
        )
        val after = EditorPerfLogger.RuntimeMemSnapshot(
            usedHeapMb = 48.5,
            maxHeapMb = 512.0,
            nativeHeapMb = 19.2,
            gcCount = 12L,
            gcTimeMs = 60L,
            blockingGcCount = 2L,
            blockingGcTimeMs = 30L,
            bytesAllocated = 15L * 1024L * 1024L
        )

        val formatted = EditorPerfLogger.formatMemDelta(before, after)
        assertTrue(formatted.contains("heap=48.5/512MB"))
        assertTrue(formatted.contains("d=+6.5MB"))
        assertTrue(formatted.contains("alloc=+5.00MB"))
        assertTrue(formatted.contains("gc=+2(15ms)"))
        assertTrue(formatted.contains("blockingGc=+1(18ms)"))
    }

    @Test
    fun captureMemSnapshot_returnsValidHeapBoundsOnJvm() {
        val snap = EditorPerfLogger.captureMemSnapshot()
        assertTrue(snap.maxHeapMb > 0.0)
        assertTrue(snap.usedHeapMb >= 0.0)
        assertTrue(snap.gcCount >= 0L)
        assertTrue(snap.blockingGcCount >= 0L)
    }

    @Test
    fun chatLoggerLogEditor_recordsEditorTagAndDetails() {
        val filesDir = tempFolder.newFolder("app_files")
        val context = object : ContextWrapper(null) {
            override fun getFilesDir(): File = filesDir
            override fun getCacheDir(): File = File(filesDir, "cache").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
        }
        val chatLogger = ChatLogger.getInstance(context)
        chatLogger.logEditor(
            action = "FILE_OPEN",
            details = "file=App.kt total=14.20ms",
            level = LogLevel.INFO
        )

        val editorEntries = chatLogger.logs.value.filter { it.tag == "EDITOR" }
        assertTrue(editorEntries.isNotEmpty())
        val last = editorEntries.last()
        assertEquals("FILE_OPEN", last.message)
        assertEquals("file=App.kt total=14.20ms", last.details)
        assertEquals(LogLevel.INFO, last.level)
    }

    @Test
    fun perfLogger_logsLifecycleSwitchAndSpikesWithoutThrowing() {
        val filesDir = tempFolder.newFolder("perf_files")
        val context = object : ContextWrapper(null) {
            override fun getFilesDir(): File = filesDir
            override fun getCacheDir(): File = File(filesDir, "cache").apply { mkdirs() }
            override fun getApplicationContext(): Context = this
        }
        val chatLogger = ChatLogger.getInstance(context)
        val perfLogger = EditorPerfLogger.createForTesting(chatLogger)

        perfLogger.logSessionEnter("demo-ws", tabsCount = 1, activeFile = "Main.kt")
        perfLogger.markTabSwitchStart("Main.kt", "App.kt", flushMs = 1.2, chars = 1024, lines = 40, tabsCount = 2, totalBufferedChars = 2048)
        perfLogger.markFirstLayoutAfterSwitch("App.kt", chars = 1024, lines = 40)
        perfLogger.recordInputEdit("App.kt", chars = 1025, textChanged = true, historyMs = 0.4, emitMs = 0.0, totalEditMs = 12.5)
        perfLogger.recordRenderCycle("App.kt", recomposeDelta = 1, layoutCountDelta = 1, gutterDrawMs = 9.5, lineStartsMs = 0.5, findScanMs = 0.0, chars = 1025, lines = 40, wordWrap = true)
        perfLogger.logSessionExit(250L)

        val actions = chatLogger.logs.value.filter { it.tag == "EDITOR" }.map { it.message }
        assertTrue(actions.contains("EDITOR_ENTER"))
        assertTrue(actions.contains("TAB_SWITCH_START"))
        assertTrue(actions.contains("TAB_SWITCH_READY"))
        assertTrue(actions.contains("INPUT_SPIKE"))
        assertTrue(actions.contains("RENDER_SPIKE"))
        assertTrue(actions.contains("EDITOR_EXIT"))
    }
}
