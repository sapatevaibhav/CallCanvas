package com.ekaai.callcanvas.editor

import com.ekaai.callcanvas.design.Frame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeometryTest {
    private val w = 900f
    private val h = 1950f

    @Test
    fun hitTestRespectsRotation() {
        // 400x100 px bar centred at (450, 975).
        val frame = Frame.centered(0.5f, 0.5f, 400f / w, 100f / h)
        assertTrue(Geometry.hitTest(frame, 640f, 975f, w, h))
        assertFalse(Geometry.hitTest(frame, 450f, 1150f, w, h))
        val rotated = frame.copy(rotation = 90f)
        assertFalse(Geometry.hitTest(rotated, 640f, 975f, w, h))
        assertTrue(Geometry.hitTest(rotated, 450f, 1150f, w, h))
    }

    @Test
    fun resizeKeepsOppositeCornerFixed() {
        val start = Frame(100f / w, 100f / h, 200f / w, 100f / h)
        val anchor = Geometry.handlePosition(start, Handle.TOP_LEFT, w, h)
        val resized = Geometry.resize(start, Handle.BOTTOM_RIGHT, 50f, 30f, w, h, keepAspect = false, minPx = 10f)
        assertEquals(250f, resized.width * w, 0.5f)
        assertEquals(130f, resized.height * h, 0.5f)
        val after = Geometry.handlePosition(resized, Handle.TOP_LEFT, w, h)
        assertEquals(anchor.x, after.x, 0.5f)
        assertEquals(anchor.y, after.y, 0.5f)
    }

    @Test
    fun resizeOfRotatedFrameKeepsOppositeCornerFixed() {
        val start = Frame(300f / w, 800f / h, 200f / w, 100f / h, rotation = 30f)
        val anchor = Geometry.handlePosition(start, Handle.TOP_LEFT, w, h)
        val resized = Geometry.resize(start, Handle.BOTTOM_RIGHT, 40f, 60f, w, h, keepAspect = false, minPx = 10f)
        val after = Geometry.handlePosition(resized, Handle.TOP_LEFT, w, h)
        assertEquals(anchor.x, after.x, 0.5f)
        assertEquals(anchor.y, after.y, 0.5f)
        assertEquals(30f, resized.rotation, 0f)
    }

    @Test
    fun edgeHandleChangesOneDimension() {
        val start = Frame(0.1f, 0.1f, 0.2f, 0.1f)
        val resized = Geometry.resize(start, Handle.RIGHT, 90f, 500f, w, h, keepAspect = true, minPx = 10f)
        assertEquals(start.height, resized.height, 1e-5f)
        assertEquals(start.width * w + 90f, resized.width * w, 0.5f)
    }

    @Test
    fun cornerResizeCanKeepAspect() {
        val start = Frame(0.1f, 0.1f, 200f / w, 100f / h)
        val resized = Geometry.resize(start, Handle.BOTTOM_RIGHT, 100f, 0f, w, h, keepAspect = true, minPx = 10f)
        assertEquals(2f, (resized.width * w) / (resized.height * h), 0.01f)
    }

    @Test
    fun resizeRespectsMinimumSize() {
        val start = Frame(0.1f, 0.1f, 100f / w, 100f / h)
        val resized = Geometry.resize(start, Handle.BOTTOM_RIGHT, -500f, -500f, w, h, keepAspect = false, minPx = 20f)
        assertEquals(20f, resized.width * w, 0.5f)
        assertEquals(20f, resized.height * h, 0.5f)
    }

    @Test
    fun rotationFromHandlePosition() {
        val frame = Frame.centered(0.5f, 0.5f, 0.2f, 0.1f)
        assertEquals(0f, Geometry.rotationAt(frame, 450f, 100f, w, h), 0.01f)
        assertEquals(90f, Geometry.rotationAt(frame, 800f, 975f, w, h), 0.01f)
        assertEquals(-90f, Geometry.rotationAt(frame, 100f, 975f, w, h), 0.01f)
    }

    @Test
    fun rotationSnapsNearMultiplesOf45() {
        assertEquals(90f, Geometry.snapRotation(87f), 0f)
        assertEquals(0f, Geometry.snapRotation(-2f), 0f)
        assertEquals(60f, Geometry.snapRotation(60f), 0f)
    }

    @Test
    fun localCoordinatesRoundTrip() {
        val frame = Frame.centered(0.5f, 0.5f, 0.2f, 0.1f, 45f)
        val handle = Geometry.handlePosition(frame, Handle.RIGHT, w, h)
        val local = Geometry.toLocal(frame, handle.x, handle.y, w, h)
        assertEquals(frame.width * w / 2f, local.x, 0.5f)
        assertEquals(0f, local.y, 0.5f)
    }

    @Test
    fun resizeRespectsSeparateWidthAndHeightMinimums() {
        val start = Frame(0.1f, 0.1f, 200f / w, 200f / h)
        val resized = Geometry.resize(
            start, Handle.BOTTOM_RIGHT, -500f, -500f, w, h, false, 10f, minWidthPx = 120f, minHeightPx = 60f,
        )
        assertEquals(120f, resized.width * w, 0.5f)
        assertEquals(60f, resized.height * h, 0.5f)
        val keep = Geometry.resize(
            start, Handle.TOP_LEFT, 500f, 500f, w, h, true, 10f, minWidthPx = 120f, minHeightPx = 60f,
        )
        assertTrue(keep.width * w >= 119.5f && keep.height * h >= 59.5f)
    }
}
