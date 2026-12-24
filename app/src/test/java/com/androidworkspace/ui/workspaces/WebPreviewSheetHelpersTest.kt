package com.androidworkspace.ui.workspaces

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebPreviewSheetHelpersTest {

    @Test
    fun clampNonNegativeDp_clampsNegativeSpringOvershootToZero() {
        assertEquals(0.dp, clampNonNegativeDp((-12).dp))
        assertEquals(0.dp, clampNonNegativeDp((-0.01f).dp))
        assertEquals(0.dp, clampNonNegativeDp(0.dp))
        assertEquals(12.dp, clampNonNegativeDp(12.dp))
    }

    @Test
    fun computeSimulatedFitScale_clampsRangeAndHandlesInvalidInputs() {
        assertEquals(1f, computeSimulatedFitScale(0f, 1280), 0.0001f)
        assertEquals(1f, computeSimulatedFitScale(-300f, 1280), 0.0001f)
        assertEquals(1f, computeSimulatedFitScale(390f, 0), 0.0001f)
        assertEquals(390f / 1280f, computeSimulatedFitScale(390f, 1280), 0.0001f)
        assertEquals(0.2f, computeSimulatedFitScale(100f, 1280), 0.0001f)
        assertEquals(1f, computeSimulatedFitScale(1600f, 1280), 0.0001f)
    }

    @Test
    fun buildViewportMetaScript_restoresOriginalViewportWhenMobileOrWideEnough() {
        val mobileScript = buildViewportMetaScript(
            targetWidthPx = PreviewViewport.MOBILE.simulatedWidthPx,
            fitToWidth = true,
            containerWidthDp = 390f
        )
        assertTrue(mobileScript.contains("window.__agyOrigViewport"))
        assertTrue(mobileScript.contains("data-agy-injected"))
        assertTrue(mobileScript.contains("dispatchEvent(new Event('resize'))"))
        assertFalse(mobileScript.contains("width=1280"))

        val wideTabletScript = buildViewportMetaScript(
            targetWidthPx = PreviewViewport.TABLET.simulatedWidthPx,
            fitToWidth = true,
            containerWidthDp = 900f
        )
        assertTrue(wideTabletScript.contains("window.__agyOrigViewport"))
        assertFalse(wideTabletScript.contains("width=768"))
    }

    @Test
    fun buildViewportMetaScript_injectsTargetWidthAndScaleWhenSimulatingDesktopOrTablet() {
        val desktopFitScript = buildViewportMetaScript(
            targetWidthPx = PreviewViewport.DESKTOP.simulatedWidthPx,
            fitToWidth = true,
            containerWidthDp = 390f
        )
        assertTrue(desktopFitScript.contains("width=1280, initial-scale=0.305"))
        assertTrue(desktopFitScript.contains("dispatchEvent(new Event('resize'))"))

        val desktopFullScript = buildViewportMetaScript(
            targetWidthPx = PreviewViewport.DESKTOP.simulatedWidthPx,
            fitToWidth = false,
            containerWidthDp = 390f
        )
        assertTrue(desktopFullScript.contains("width=1280, initial-scale=1.000"))

        val tabletFitScript = buildViewportMetaScript(
            targetWidthPx = PreviewViewport.TABLET.simulatedWidthPx,
            fitToWidth = true,
            containerWidthDp = 384f
        )
        assertTrue(tabletFitScript.contains("width=768, initial-scale=0.500"))
    }

    @Test
    fun previewViewport_desktopUsesFullWidthAnd1280SimulatedWidth() {
        assertEquals(390, PreviewViewport.MOBILE.widthDp)
        assertNull(PreviewViewport.MOBILE.simulatedWidthPx)

        assertEquals(768, PreviewViewport.TABLET.widthDp)
        assertEquals(768, PreviewViewport.TABLET.simulatedWidthPx)

        assertNull(PreviewViewport.DESKTOP.widthDp)
        assertEquals(1280, PreviewViewport.DESKTOP.simulatedWidthPx)
        assertTrue(DESKTOP_PREVIEW_USER_AGENT.contains("X11; Linux x86_64"))
    }
}
