package com.androidworkspace.ui.terminal

import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import com.termux.terminal.TerminalSession
import com.termux.view.TerminalView
import com.termux.view.TerminalViewClient
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Custom flicker-free frontend container wrapping Termux's final [TerminalView].
 *
 * Eliminates common terminal flicker causes on Android Compose screens:
 * 1. Coalesces bursty PTY redraws to at most one [TerminalView.onScreenUpdated] pass per vsync
 *    via [postOnAnimation].
 * 2. Debounces rapid container size changes during IME/layout animations so the inner
 *    [TerminalView] (and underlying PTY) is not flooded with redundant TIOCSWINSZ resizes.
 * 3. Uses an opaque dark background without hardware-layer alpha blending churn.
 */
class FlickerFreeTerminalView(context: Context) : FrameLayout(context) {

    val terminalView: TerminalView = TerminalView(context, null).apply {
        isFocusable = true
        isFocusableInTouchMode = true
        isVerticalScrollBarEnabled = true
        isHorizontalScrollBarEnabled = false
        setBackgroundColor(TERMINAL_BG_INT)
        setLayerType(View.LAYER_TYPE_NONE, null)
    }

    val currentSession: TerminalSession?
        get() = terminalView.currentSession

    private val frameUpdatePending = AtomicBoolean(false)
    private var hasCompletedInitialLayout = false
    private var lastAppliedWidth = -1
    private var lastAppliedHeight = -1
    private var pendingResizeRunnable: Runnable? = null
    private var typefaceApplied = false

    private val frameUpdateRunnable = Runnable {
        frameUpdatePending.set(false)
        if (isAttachedToWindow && terminalView.currentSession != null) {
            terminalView.onScreenUpdated()
        }
    }

    init {
        setBackgroundColor(TERMINAL_BG_INT)
        setLayerType(View.LAYER_TYPE_NONE, null)
        isFocusable = false
        descendantFocusability = FOCUS_AFTER_DESCENDANTS
        addView(terminalView, LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    fun setTextSize(textSizePx: Int) {
        terminalView.setTextSize(textSizePx)
        // Termux TerminalView.setTypeface dereferences mRenderer.mTextSize, which is null
        // until setTextSize() initializes mRenderer.
        if (!typefaceApplied) {
            typefaceApplied = true
            terminalView.setTypeface(Typeface.MONOSPACE)
        }
    }

    fun setTerminalViewClient(client: TerminalViewClient) {
        terminalView.setTerminalViewClient(client)
    }

    fun stopTextSelectionMode() {
        terminalView.stopTextSelectionMode()
    }

    fun focusTerminal(): Boolean = terminalView.requestFocus()

    override fun requestFocus(direction: Int, previouslyFocusedRect: Rect?): Boolean {
        return terminalView.requestFocus(direction, previouslyFocusedRect)
    }

    /**
     * Schedules at most one terminal redraw per animation frame to prevent tearing and flicker
     * during rapid stdout/stderr bursts (e.g., builds, installs, CLI spinners).
     */
    fun requestCoalescedScreenUpdate() {
        if (frameUpdatePending.compareAndSet(false, true)) {
            postOnAnimation(frameUpdateRunnable)
        }
    }

    /**
     * Attaches [session] cleanly, cancelling stale redraw callbacks and scheduling one crisp refresh.
     */
    fun attachSessionCleanly(session: TerminalSession?) {
        if (terminalView.currentSession === session) return
        terminalView.stopTextSelectionMode()
        removeCallbacks(frameUpdateRunnable)
        frameUpdatePending.set(false)
        terminalView.attachSession(session)
        if (session != null) {
            requestCoalescedScreenUpdate()
        } else {
            terminalView.invalidate()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)

        val targetW = if (!hasCompletedInitialLayout || lastAppliedWidth <= 0) w else lastAppliedWidth
        val targetH = if (!hasCompletedInitialLayout || lastAppliedHeight <= 0) h else lastAppliedHeight
        terminalView.measure(
            MeasureSpec.makeMeasureSpec(targetW.coerceAtLeast(0), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(targetH.coerceAtLeast(0), MeasureSpec.EXACTLY)
        )
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val w = right - left
        val h = bottom - top
        if (w <= 0 || h <= 0) return

        if (!hasCompletedInitialLayout) {
            hasCompletedInitialLayout = true
            lastAppliedWidth = w
            lastAppliedHeight = h
            terminalView.layout(0, 0, w, h)
            requestCoalescedScreenUpdate()
            return
        }

        if (w == lastAppliedWidth && h == lastAppliedHeight) {
            terminalView.layout(0, 0, lastAppliedWidth, lastAppliedHeight)
            return
        }

        // Keep the current rendered bounds stable while animating and apply the new PTY size
        // once resizing settles.
        terminalView.layout(0, 0, lastAppliedWidth, lastAppliedHeight)
        pendingResizeRunnable?.let { removeCallbacks(it) }
        val runnable = Runnable {
            if (isAttachedToWindow && (w != lastAppliedWidth || h != lastAppliedHeight)) {
                lastAppliedWidth = w
                lastAppliedHeight = h
                requestLayout()
                requestCoalescedScreenUpdate()
            }
        }
        pendingResizeRunnable = runnable
        postDelayed(runnable, RESIZE_DEBOUNCE_MS)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(frameUpdateRunnable)
        pendingResizeRunnable?.let { removeCallbacks(it) }
        pendingResizeRunnable = null
        frameUpdatePending.set(false)
        super.onDetachedFromWindow()
    }

    companion object {
        val TERMINAL_BG_INT: Int = Color.parseColor("#0B0E14")
        private const val RESIZE_DEBOUNCE_MS = 80L
    }
}
