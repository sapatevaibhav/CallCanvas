package com.ekaai.callcanvas.editor

import com.ekaai.callcanvas.design.Frame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapperTest {
    private val w = 1000f
    private val h = 2000f
    private val snapper = Snapper(thresholdPx = 10f)

    @Test
    fun snapsCentreToCanvasCentre() {
        val frame = Frame.centered(0.505f, 0.3f, 0.2f, 0.1f)
        val result = snapper.snapMove(frame, emptyList(), w, h)
        assertEquals(0.5f, result.frame.centerX, 1e-5f)
        assertTrue(0.5f in result.verticalGuides)
    }

    @Test
    fun snapsEdgeToOtherElement() {
        val other = Frame(0.2f, 0.4f, 0.3f, 0.1f)
        val frame = Frame(0.1f, 0.505f, 0.2f, 0.05f) // top 10 px below the other's bottom
        val result = snapper.snapMove(frame, listOf(other), w, h)
        assertEquals(other.bottom, result.frame.y, 1e-5f)
        assertTrue(other.bottom in result.horizontalGuides)
    }

    @Test
    fun noSnapOutsideThreshold() {
        val frame = Frame(0.123f, 0.333f, 0.111f, 0.0517f)
        val result = snapper.snapMove(frame, emptyList(), w, h)
        assertEquals(frame, result.frame)
        assertTrue(result.verticalGuides.isEmpty() && result.horizontalGuides.isEmpty())
    }

    @Test
    fun sizeIsNeverChangedBySnapping() {
        val frame = Frame(0.004f, 0.996f - 0.1f, 0.3f, 0.1f)
        val result = snapper.snapMove(frame, emptyList(), w, h)
        assertEquals(frame.width, result.frame.width, 0f)
        assertEquals(0f, result.frame.x, 1e-5f)
        assertEquals(1f, result.frame.bottom, 1e-5f)
    }
}
