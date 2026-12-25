package com.androidworkspace.ui.editor

import android.content.Context
import android.os.Debug
import android.view.Choreographer
import com.androidworkspace.service.ChatLogger
import com.androidworkspace.service.LogLevel
import java.util.Locale

/**
 * Lightweight, allocation-conscious performance & GC diagnostic logger for the Code Editor.
 * Writes structured timings, frame jank windows, and ART GC stats into [ChatLogger] under tag `"EDITOR"`.
 */
class EditorPerfLogger private constructor(private val chatLogger: ChatLogger?) {

    data class RuntimeMemSnapshot(
        val usedHeapMb: Double,
        val maxHeapMb: Double,
        val nativeHeapMb: Double,
        val gcCount: Long,
        val gcTimeMs: Long,
        val blockingGcCount: Long,
        val blockingGcTimeMs: Long,
        val bytesAllocated: Long
    )

    companion object {
        private const val JANK_FRAME_MS = 16.7
        private const val HEAVY_FRAME_MS = 50.0
        private const val FRAME_SPIKE_MIN_INTERVAL_NS = 500_000_000L
        private const val FRAME_WINDOW_FLUSH_NS = 2_000_000_000L
        private const val HEARTBEAT_WINDOW_FLUSH_NS = 5_000_000_000L
        private const val EDIT_FLUSH_INTERVAL_NS = 1_500_000_000L
        private const val RENDER_FLUSH_INTERVAL_NS = 1_500_000_000L
        private const val HIGHLIGHT_THROTTLE_NS = 1_000_000_000L
        private const val BYTES_PER_MB = 1024.0 * 1024.0

        @Volatile
        private var INSTANCE: EditorPerfLogger? = null

        fun getInstance(context: Context): EditorPerfLogger {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: EditorPerfLogger(
                    runCatching { ChatLogger.getInstance(context.applicationContext ?: context) }.getOrNull()
                ).also { INSTANCE = it }
            }
        }

        internal fun createForTesting(chatLogger: ChatLogger? = null): EditorPerfLogger =
            EditorPerfLogger(chatLogger)

        fun captureMemSnapshot(): RuntimeMemSnapshot {
            val rt = Runtime.getRuntime()
            val total = rt.totalMemory()
            val free = rt.freeMemory()
            val max = rt.maxMemory()
            val usedMb = (total - free).coerceAtLeast(0L) / BYTES_PER_MB
            val maxMb = max.coerceAtLeast(1L) / BYTES_PER_MB
            val nativeMb = runCatching { Debug.getNativeHeapAllocatedSize() }.getOrDefault(0L) / BYTES_PER_MB

            val gcCount = readRuntimeStatLong("art.gc.gc-count")
            val gcTimeMs = readRuntimeStatLong("art.gc.gc-time")
            val blockingGcCount = readRuntimeStatLong("art.gc.blocking-gc-count")
            val blockingGcTimeMs = readRuntimeStatLong("art.gc.blocking-gc-time")
            val bytesAllocated = readRuntimeStatLong("art.gc.bytes-allocated")

            return RuntimeMemSnapshot(
                usedHeapMb = usedMb,
                maxHeapMb = maxMb,
                nativeHeapMb = nativeMb,
                gcCount = gcCount,
                gcTimeMs = gcTimeMs,
                blockingGcCount = blockingGcCount,
                blockingGcTimeMs = blockingGcTimeMs,
                bytesAllocated = bytesAllocated
            )
        }

        private fun readRuntimeStatLong(name: String): Long {
            return runCatching { Debug.getRuntimeStat(name)?.toLongOrNull() ?: 0L }.getOrDefault(0L)
        }

        internal fun formatMemDelta(before: RuntimeMemSnapshot, after: RuntimeMemSnapshot): String {
            val gcDelta = (after.gcCount - before.gcCount).coerceAtLeast(0L)
            val gcTimeDelta = (after.gcTimeMs - before.gcTimeMs).coerceAtLeast(0L)
            val blockDelta = (after.blockingGcCount - before.blockingGcCount).coerceAtLeast(0L)
            val blockTimeDelta = (after.blockingGcTimeMs - before.blockingGcTimeMs).coerceAtLeast(0L)
            val allocMb = (after.bytesAllocated - before.bytesAllocated).coerceAtLeast(0L) / BYTES_PER_MB
            val heapDeltaMb = after.usedHeapMb - before.usedHeapMb
            return String.format(
                Locale.US,
                "heap=%.1f/%.0fMB (d=%+.1fMB) native=%.1fMB alloc=+%.2fMB gc=+%d(%dms) blockingGc=+%d(%dms)",
                after.usedHeapMb,
                after.maxHeapMb,
                heapDeltaMb,
                after.nativeHeapMb,
                allocMb,
                gcDelta,
                gcTimeDelta,
                blockDelta,
                blockTimeDelta
            )
        }

        private fun nsToMs(ns: Long): Double = ns / 1_000_000.0
    }

    // Active editor context snapshot (updated by UI/ViewModel for enriching frame/GC logs)
    @Volatile var activeFileName: String = "<none>"
    @Volatile var activeFileChars: Int = 0
    @Volatile var activeFileLines: Int = 0
    @Volatile var activeWordWrap: Boolean = true
    @Volatile var openTabsCount: Int = 0

    // Pending tab-switch end-to-end timing (selectTab -> first onTextLayout)
    @Volatile private var pendingTabSwitchStartNs: Long = 0L
    @Volatile private var pendingTabSwitchName: String? = null
    @Volatile private var pendingTabSwitchFrom: String? = null
    @Volatile private var pendingTabSwitchMem: RuntimeMemSnapshot? = null

    // Frame monitor state (Main-thread only)
    private var choreographer: Choreographer? = null
    private var frameMonitorRunning = false
    private var lastFrameNanos = 0L
    private var lastSpikeLogNs = 0L
    private var frameWindowStartNs = 0L
    private var frameWindowStartMem: RuntimeMemSnapshot? = null
    private var frameCount = 0
    private var jankFrameCount = 0
    private var heavyFrameCount = 0
    private var maxFrameMs = 0.0
    private var totalFrameMs = 0.0

    // Aggregated typing metrics (Main-thread)
    private var editWindowStartNs = 0L
    private var editCount = 0
    private var editTextChangedCount = 0
    private var editSelectionOnlyCount = 0
    private var editTotalMs = 0.0
    private var editMaxMs = 0.0
    private var editHistoryTotalMs = 0.0
    private var editEmitTotalMs = 0.0

    // Aggregated render/layout metrics (Main-thread)
    private var renderWindowStartNs = 0L
    private var renderRecomposeCount = 0
    private var renderLayoutCount = 0
    private var renderGutterDraws = 0
    private var renderGutterTotalMs = 0.0
    private var renderGutterMaxMs = 0.0
    private var renderLineStartsTotalMs = 0.0
    private var renderFindScanTotalMs = 0.0
    private var renderHighlightLastLogNs = 0L

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!frameMonitorRunning) return
            if (lastFrameNanos != 0L) {
                val frameMs = (frameTimeNanos - lastFrameNanos) / 1_000_000.0
                frameCount++
                totalFrameMs += frameMs
                if (frameMs > maxFrameMs) maxFrameMs = frameMs
                if (frameMs > JANK_FRAME_MS) jankFrameCount++
                if (frameMs >= HEAVY_FRAME_MS) {
                    heavyFrameCount++
                    if (frameTimeNanos - lastSpikeLogNs >= FRAME_SPIKE_MIN_INTERVAL_NS) {
                        lastSpikeLogNs = frameTimeNanos
                        val nowMem = captureMemSnapshot()
                        val baseMem = frameWindowStartMem ?: nowMem
                        val blockDelta = (nowMem.blockingGcCount - baseMem.blockingGcCount).coerceAtLeast(0L)
                        val blockTimeDelta = (nowMem.blockingGcTimeMs - baseMem.blockingGcTimeMs).coerceAtLeast(0L)
                        val gcDelta = (nowMem.gcCount - baseMem.gcCount).coerceAtLeast(0L)
                        emit(
                            level = LogLevel.WARN,
                            action = "FRAME_SPIKE",
                            details = String.format(
                                Locale.US,
                                "frame=%.1fms file=%s chars=%d lines=%d wrap=%s tabs=%d | %s (sinceWindow: gc=+%d blockGc=+%d/%dms)",
                                frameMs,
                                activeFileName,
                                activeFileChars,
                                activeFileLines,
                                activeWordWrap,
                                openTabsCount,
                                formatMemDelta(baseMem, nowMem),
                                gcDelta,
                                blockDelta,
                                blockTimeDelta
                            )
                        )
                    }
                }
            }
            lastFrameNanos = frameTimeNanos

            if (frameWindowStartNs == 0L) {
                frameWindowStartNs = frameTimeNanos
                frameWindowStartMem = captureMemSnapshot()
            } else {
                val elapsedNs = frameTimeNanos - frameWindowStartNs
                if (elapsedNs >= FRAME_WINDOW_FLUSH_NS) {
                    flushFrameWindow(frameTimeNanos, elapsedNs)
                }
            }

            choreographer?.postFrameCallback(this)
        }
    }

    fun startFrameMonitor() {
        if (frameMonitorRunning) return
        val instance = runCatching { Choreographer.getInstance() }.getOrNull() ?: return
        choreographer = instance
        frameMonitorRunning = true
        lastFrameNanos = 0L
        frameWindowStartNs = 0L
        frameWindowStartMem = null
        frameCount = 0
        jankFrameCount = 0
        heavyFrameCount = 0
        maxFrameMs = 0.0
        totalFrameMs = 0.0
        instance.postFrameCallback(frameCallback)
    }

    fun stopFrameMonitor() {
        if (!frameMonitorRunning) return
        frameMonitorRunning = false
        choreographer?.removeFrameCallback(frameCallback)
        if (frameCount > 0 && frameWindowStartNs > 0L) {
            flushFrameWindow(System.nanoTime(), System.nanoTime() - frameWindowStartNs, force = true)
        }
        choreographer = null
    }

    private fun flushFrameWindow(nowNs: Long, elapsedNs: Long, force: Boolean = false) {
        if (frameCount <= 0) return
        val nowMem = captureMemSnapshot()
        val startMem = frameWindowStartMem ?: nowMem
        val gcDelta = (nowMem.gcCount - startMem.gcCount).coerceAtLeast(0L)
        val blockDelta = (nowMem.blockingGcCount - startMem.blockingGcCount).coerceAtLeast(0L)
        val allocMb = (nowMem.bytesAllocated - startMem.bytesAllocated).coerceAtLeast(0L) / BYTES_PER_MB

        val hasNotableActivity = jankFrameCount > 0 || blockDelta > 0 || allocMb >= 4.0
        val shouldEmit = force || hasNotableActivity || elapsedNs >= HEARTBEAT_WINDOW_FLUSH_NS
        if (!shouldEmit) return

        val avgMs = totalFrameMs / frameCount.coerceAtLeast(1)
        val level = when {
            heavyFrameCount > 0 || blockDelta > 0 -> LogLevel.WARN
            jankFrameCount >= 3 -> LogLevel.INFO
            else -> LogLevel.DEBUG
        }
        val windowSec = elapsedNs / 1_000_000_000.0
        val allocRateMbS = if (windowSec > 0.05) allocMb / windowSec else 0.0

        emit(
            level = level,
            action = if (hasNotableActivity) "FRAME_WINDOW" else "IDLE_HEARTBEAT",
            details = String.format(
                Locale.US,
                "win=%.1fs frames=%d avg=%.1fms max=%.1fms jank16=%d heavy50=%d file=%s chars=%d lines=%d tabs=%d allocRate=%.2fMB/s | %s",
                windowSec,
                frameCount,
                avgMs,
                maxFrameMs,
                jankFrameCount,
                heavyFrameCount,
                activeFileName,
                activeFileChars,
                activeFileLines,
                openTabsCount,
                allocRateMbS,
                formatMemDelta(startMem, nowMem)
            )
        )

        frameWindowStartNs = nowNs
        frameWindowStartMem = nowMem
        frameCount = 0
        jankFrameCount = 0
        heavyFrameCount = 0
        maxFrameMs = 0.0
        totalFrameMs = 0.0
    }

    fun updateActiveContext(
        fileName: String?,
        chars: Int,
        lines: Int,
        wordWrap: Boolean,
        tabsCount: Int
    ) {
        activeFileName = fileName ?: "<none>"
        activeFileChars = chars
        activeFileLines = lines
        activeWordWrap = wordWrap
        openTabsCount = tabsCount
    }

    fun logSessionEnter(workspaceName: String?, tabsCount: Int, activeFile: String?) {
        val mem = captureMemSnapshot()
        emit(
            level = LogLevel.INFO,
            action = "EDITOR_ENTER",
            details = String.format(
                Locale.US,
                "ws=%s tabs=%d active=%s heap=%.1f/%.0fMB native=%.1fMB gcTotal=%d(%dms) blockingGcTotal=%d(%dms)",
                workspaceName ?: "<none>",
                tabsCount,
                activeFile ?: "<none>",
                mem.usedHeapMb,
                mem.maxHeapMb,
                mem.nativeHeapMb,
                mem.gcCount,
                mem.gcTimeMs,
                mem.blockingGcCount,
                mem.blockingGcTimeMs
            )
        )
    }

    fun logSessionExit(durationMs: Long) {
        flushEditWindow(System.nanoTime(), force = true)
        flushRenderWindow(System.nanoTime(), force = true)
        val mem = captureMemSnapshot()
        emit(
            level = LogLevel.INFO,
            action = "EDITOR_EXIT",
            details = String.format(
                Locale.US,
                "sessionMs=%d tabs=%d heap=%.1f/%.0fMB native=%.1fMB gcTotal=%d blockingGcTotal=%d",
                durationMs,
                openTabsCount,
                mem.usedHeapMb,
                mem.maxHeapMb,
                mem.nativeHeapMb,
                mem.gcCount,
                mem.blockingGcCount
            )
        )
    }

    fun logFileOpen(
        fileName: String,
        ext: String,
        bytes: Long,
        chars: Int,
        lines: Int,
        canonMs: Double,
        ioMs: Double,
        applyMs: Double,
        totalMs: Double,
        isBinary: Boolean,
        isTruncated: Boolean,
        tabsCount: Int,
        totalBufferedChars: Int,
        memBefore: RuntimeMemSnapshot,
        memAfter: RuntimeMemSnapshot
    ) {
        val level = if (totalMs >= 50.0) LogLevel.WARN else LogLevel.INFO
        emit(
            level = level,
            action = "FILE_OPEN",
            details = String.format(
                Locale.US,
                "file=%s ext=%s bytes=%d chars=%d lines=%d binary=%s trunc=%s | total=%.2fms (canon=%.2f io=%.2f apply=%.2f) | tabs=%d bufChars=%d | %s",
                fileName,
                ext.ifBlank { "-" },
                bytes,
                chars,
                lines,
                isBinary,
                isTruncated,
                totalMs,
                canonMs,
                ioMs,
                applyMs,
                tabsCount,
                totalBufferedChars,
                formatMemDelta(memBefore, memAfter)
            )
        )
    }

    fun markTabSwitchStart(
        fromFile: String?,
        toFile: String,
        flushMs: Double,
        chars: Int,
        lines: Int,
        tabsCount: Int,
        totalBufferedChars: Int
    ) {
        val now = System.nanoTime()
        pendingTabSwitchStartNs = now
        pendingTabSwitchName = toFile
        pendingTabSwitchFrom = fromFile
        pendingTabSwitchMem = captureMemSnapshot()
        emit(
            level = if (flushMs >= 16.0) LogLevel.WARN else LogLevel.INFO,
            action = "TAB_SWITCH_START",
            details = String.format(
                Locale.US,
                "%s -> %s flush=%.2fms chars=%d lines=%d tabs=%d bufChars=%d",
                fromFile ?: "<none>",
                toFile,
                flushMs,
                chars,
                lines,
                tabsCount,
                totalBufferedChars
            )
        )
    }

    fun markFirstLayoutAfterSwitch(fileName: String, chars: Int, lines: Int) {
        val startNs = pendingTabSwitchStartNs
        val expected = pendingTabSwitchName ?: return
        if (startNs <= 0L) return
        if (fileName.isNotEmpty() && fileName != expected) return

        val elapsedMs = nsToMs(System.nanoTime() - startNs)
        val beforeMem = pendingTabSwitchMem
        pendingTabSwitchStartNs = 0L
        pendingTabSwitchName = null
        pendingTabSwitchMem = null

        val memInfo = if (beforeMem != null) {
            formatMemDelta(beforeMem, captureMemSnapshot())
        } else {
            ""
        }
        emit(
            level = if (elapsedMs >= 32.0) LogLevel.WARN else LogLevel.INFO,
            action = "TAB_SWITCH_READY",
            details = String.format(
                Locale.US,
                "%s -> %s readyIn=%.2fms chars=%d lines=%d | %s",
                pendingTabSwitchFrom ?: "<none>",
                expected,
                elapsedMs,
                chars,
                lines,
                memInfo
            )
        )
        pendingTabSwitchFrom = null
    }

    fun logHighlightPass(
        ext: String,
        fileLabel: String,
        chars: Int,
        lineCount: Int,
        filterMs: Double,
        docCacheHit: Boolean,
        lineHits: Int,
        lineMisses: Int,
        cacheSize: Int,
        totalSpans: Int
    ) {
        val now = System.nanoTime()
        val isSlow = filterMs >= 4.0
        val isInitialMiss = !docCacheHit && (now - renderHighlightLastLogNs >= HIGHLIGHT_THROTTLE_NS || isSlow)
        if (!isInitialMiss) return
        renderHighlightLastLogNs = now
        emit(
            level = if (filterMs >= 16.0) LogLevel.WARN else LogLevel.DEBUG,
            action = "HIGHLIGHT",
            details = String.format(
                Locale.US,
                "file=%s ext=%s chars=%d lines=%d ms=%.2f docHit=%s lineHits=%d lineMisses=%d cacheSize=%d spans=%d",
                fileLabel.ifBlank { "-" },
                ext.ifBlank { "-" },
                chars,
                lineCount,
                filterMs,
                docCacheHit,
                lineHits,
                lineMisses,
                cacheSize,
                totalSpans
            )
        )
    }

    fun recordRenderCycle(
        fileLabel: String,
        recomposeDelta: Int,
        layoutCountDelta: Int,
        gutterDrawMs: Double,
        lineStartsMs: Double,
        findScanMs: Double,
        chars: Int,
        lines: Int,
        wordWrap: Boolean
    ) {
        val now = System.nanoTime()
        if (renderWindowStartNs == 0L) {
            renderWindowStartNs = now
        }
        renderRecomposeCount += recomposeDelta
        renderLayoutCount += layoutCountDelta
        if (gutterDrawMs >= 0.0) {
            renderGutterDraws++
            renderGutterTotalMs += gutterDrawMs
            if (gutterDrawMs > renderGutterMaxMs) renderGutterMaxMs = gutterDrawMs
        }
        renderLineStartsTotalMs += lineStartsMs
        renderFindScanTotalMs += findScanMs

        val spike = gutterDrawMs >= 8.0 || lineStartsMs >= 8.0 || findScanMs >= 8.0
        if (spike) {
            emit(
                level = LogLevel.WARN,
                action = "RENDER_SPIKE",
                details = String.format(
                    Locale.US,
                    "file=%s chars=%d lines=%d wrap=%s gutterMs=%.2f lineStartsMs=%.2f findScanMs=%.2f",
                    fileLabel.ifBlank { activeFileName },
                    chars,
                    lines,
                    wordWrap,
                    gutterDrawMs.coerceAtLeast(0.0),
                    lineStartsMs,
                    findScanMs
                )
            )
        }

        if (now - renderWindowStartNs >= RENDER_FLUSH_INTERVAL_NS) {
            flushRenderWindow(now)
        }
    }

    fun flushRenderWindow(nowNs: Long = System.nanoTime(), force: Boolean = false) {
        val hasData = renderRecomposeCount > 0 || renderLayoutCount > 0 || renderGutterDraws > 0
        if (!hasData) {
            renderWindowStartNs = nowNs
            return
        }
        if (!force && (nowNs - renderWindowStartNs) < RENDER_FLUSH_INTERVAL_NS) return

        val avgGutterMs = if (renderGutterDraws > 0) renderGutterTotalMs / renderGutterDraws else 0.0
        val level = if (renderGutterMaxMs >= 8.0 || renderRecomposeCount >= 30) LogLevel.WARN else LogLevel.DEBUG
        emit(
            level = level,
            action = "RENDER_STATS",
            details = String.format(
                Locale.US,
                "file=%s recomposes=%d textLayouts=%d gutterDraws=%d avgGutter=%.2fms maxGutter=%.2fms lineStarts=%.2fms findScan=%.2fms chars=%d lines=%d wrap=%s",
                activeFileName,
                renderRecomposeCount,
                renderLayoutCount,
                renderGutterDraws,
                avgGutterMs,
                renderGutterMaxMs,
                renderLineStartsTotalMs,
                renderFindScanTotalMs,
                activeFileChars,
                activeFileLines,
                activeWordWrap
            )
        )
        renderWindowStartNs = nowNs
        renderRecomposeCount = 0
        renderLayoutCount = 0
        renderGutterDraws = 0
        renderGutterTotalMs = 0.0
        renderGutterMaxMs = 0.0
        renderLineStartsTotalMs = 0.0
        renderFindScanTotalMs = 0.0
    }

    fun recordInputEdit(
        fileName: String,
        chars: Int,
        textChanged: Boolean,
        historyMs: Double,
        emitMs: Double,
        totalEditMs: Double
    ) {
        val now = System.nanoTime()
        if (editWindowStartNs == 0L) {
            editWindowStartNs = now
        }
        editCount++
        if (textChanged) editTextChangedCount++ else editSelectionOnlyCount++
        editTotalMs += totalEditMs
        if (totalEditMs > editMaxMs) editMaxMs = totalEditMs
        editHistoryTotalMs += historyMs
        editEmitTotalMs += emitMs

        if (totalEditMs >= 8.0) {
            emit(
                level = LogLevel.WARN,
                action = "INPUT_SPIKE",
                details = String.format(
                    Locale.US,
                    "file=%s chars=%d textChanged=%s total=%.2fms (history=%.2f emit=%.2f)",
                    fileName,
                    chars,
                    textChanged,
                    totalEditMs,
                    historyMs,
                    emitMs
                )
            )
        }
        if (now - editWindowStartNs >= EDIT_FLUSH_INTERVAL_NS) {
            flushEditWindow(now)
        }
    }

    private fun flushEditWindow(nowNs: Long, force: Boolean = false) {
        if (editCount <= 0) {
            editWindowStartNs = nowNs
            return
        }
        if (!force && (nowNs - editWindowStartNs) < EDIT_FLUSH_INTERVAL_NS) return
        val avgMs = editTotalMs / editCount
        emit(
            level = if (editMaxMs >= 8.0) LogLevel.WARN else LogLevel.DEBUG,
            action = "INPUT_STATS",
            details = String.format(
                Locale.US,
                "file=%s events=%d (textEdits=%d cursorSel=%d) avg=%.2fms max=%.2fms histTotal=%.2fms emitTotal=%.2fms chars=%d",
                activeFileName,
                editCount,
                editTextChangedCount,
                editSelectionOnlyCount,
                avgMs,
                editMaxMs,
                editHistoryTotalMs,
                editEmitTotalMs,
                activeFileChars
            )
        )
        editWindowStartNs = nowNs
        editCount = 0
        editTextChangedCount = 0
        editSelectionOnlyCount = 0
        editTotalMs = 0.0
        editMaxMs = 0.0
        editHistoryTotalMs = 0.0
        editEmitTotalMs = 0.0
    }

    fun logSave(
        fileName: String,
        bytes: Int,
        ioMs: Double,
        totalMs: Double,
        tabsSaved: Int = 1
    ) {
        emit(
            level = if (totalMs >= 50.0) LogLevel.WARN else LogLevel.INFO,
            action = "FILE_SAVE",
            details = String.format(
                Locale.US,
                "file=%s bytes=%d tabsSaved=%d io=%.2fms total=%.2fms",
                fileName,
                bytes,
                tabsSaved,
                ioMs,
                totalMs
            )
        )
    }

    fun logExplorerList(subpath: String, entryCount: Int, durationMs: Double) {
        emit(
            level = if (durationMs >= 40.0) LogLevel.WARN else LogLevel.INFO,
            action = "EXPLORER_LIST",
            details = String.format(
                Locale.US,
                "subpath=/%s entries=%d ms=%.2f",
                subpath,
                entryCount,
                durationMs
            )
        )
    }

    fun logProjectScan(workspaceName: String, projectCount: Int, durationMs: Double) {
        emit(
            level = if (durationMs >= 50.0) LogLevel.WARN else LogLevel.INFO,
            action = "PROJECT_SCAN",
            details = String.format(
                Locale.US,
                "ws=%s projects=%d ms=%.2f",
                workspaceName,
                projectCount,
                durationMs
            )
        )
    }

    fun logUiEvent(action: String, details: String, level: LogLevel = LogLevel.INFO) {
        emit(level = level, action = action, details = details)
    }

    private fun emit(level: LogLevel, action: String, details: String) {
        chatLogger?.logEditor(action = action, details = details, level = level)
    }
}
