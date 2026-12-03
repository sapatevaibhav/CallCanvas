package com.ekaai.callcanvas.editor

import com.ekaai.callcanvas.design.DesignValidator
import com.ekaai.callcanvas.design.Frame
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class Vec(val x: Float, val y: Float)

/** Resize handles; [sx] and [sy] say which edges move. */
enum class Handle(val sx: Int, val sy: Int) {
    TOP_LEFT(-1, -1), TOP(0, -1), TOP_RIGHT(1, -1), RIGHT(1, 0),
    BOTTOM_RIGHT(1, 1), BOTTOM(0, 1), BOTTOM_LEFT(-1, 1), LEFT(-1, 0);

    val isCorner get() = sx != 0 && sy != 0
}

/**
 * Transform maths in canvas pixels. Frames are normalised, so every function takes the canvas size; this keeps
 * rotation correct on non-square canvases.
 */
object Geometry {
    fun rotate(v: Vec, degrees: Float): Vec {
        val r = Math.toRadians(degrees.toDouble())
        val c = cos(r).toFloat()
        val s = sin(r).toFloat()
        return Vec(v.x * c - v.y * s, v.x * s + v.y * c)
    }

    fun center(frame: Frame, w: Float, h: Float) = Vec(frame.centerX * w, frame.centerY * h)

    /** Point in element-local pixels, origin at the frame centre, axes along the rotated frame. */
    fun toLocal(frame: Frame, x: Float, y: Float, w: Float, h: Float): Vec {
        val c = center(frame, w, h)
        return rotate(Vec(x - c.x, y - c.y), -frame.rotation)
    }

    fun hitTest(frame: Frame, x: Float, y: Float, w: Float, h: Float, slop: Float = 0f): Boolean {
        val local = toLocal(frame, x, y, w, h)
        return abs(local.x) <= frame.width * w / 2f + slop && abs(local.y) <= frame.height * h / 2f + slop
    }

    /** Position of a handle in canvas pixels. */
    fun handlePosition(frame: Frame, handle: Handle, w: Float, h: Float): Vec {
        val c = center(frame, w, h)
        val offset = rotate(Vec(handle.sx * frame.width * w / 2f, handle.sy * frame.height * h / 2f), frame.rotation)
        return Vec(c.x + offset.x, c.y + offset.y)
    }

    /** Rotation handle sits above the top edge. */
    fun rotationHandlePosition(frame: Frame, w: Float, h: Float, distance: Float): Vec {
        val c = center(frame, w, h)
        val offset = rotate(Vec(0f, -(frame.height * h / 2f + distance)), frame.rotation)
        return Vec(c.x + offset.x, c.y + offset.y)
    }

    /**
     * Resizes [start] by a pointer moved [dx], [dy] pixels since the gesture began. The opposite edge or corner stays
     * fixed. Corner handles keep the aspect ratio when [keepAspect] is set.
     */
    fun resize(
        start: Frame,
        handle: Handle,
        dx: Float,
        dy: Float,
        w: Float,
        h: Float,
        keepAspect: Boolean,
        minPx: Float,
        minWidthPx: Float = minPx,
        minHeightPx: Float = minPx,
    ): Frame {
        val local = rotate(Vec(dx, dy), -start.rotation)
        val pw = start.width * w
        val ph = start.height * h
        var newW = if (handle.sx != 0) pw + handle.sx * local.x else pw
        var newH = if (handle.sy != 0) ph + handle.sy * local.y else ph
        if (keepAspect && handle.isCorner) {
            val scale = maxOf((newW / pw + newH / ph) / 2f, minWidthPx / pw, minHeightPx / ph)
            newW = pw * scale
            newH = ph * scale
        }
        newW = newW.coerceAtLeast(minWidthPx)
        newH = newH.coerceAtLeast(minHeightPx)
        val shift = rotate(Vec(handle.sx * (newW - pw) / 2f, handle.sy * (newH - ph) / 2f), start.rotation)
        val c = center(start, w, h)
        return Frame.centered((c.x + shift.x) / w, (c.y + shift.y) / h, newW / w, newH / h, start.rotation)
    }

    /** Angle in degrees for a rotation handle dragged to [x], [y]; 0 means the handle is straight above. */
    fun rotationAt(frame: Frame, x: Float, y: Float, w: Float, h: Float): Float {
        val c = center(frame, w, h)
        // atan2 measures from the positive x axis; the handle starts straight above, a quarter turn earlier.
        val degrees = Math.toDegrees(atan2((y - c.y).toDouble(), (x - c.x).toDouble())).toFloat() + QUARTER_TURN
        return DesignValidator.normalizeRotation(degrees)
    }

    /** Snaps to multiples of 45 degrees within [threshold]. */
    fun snapRotation(degrees: Float, threshold: Float = ROTATION_SNAP): Float {
        val nearest = (degrees / SNAP_STEP).roundToInt() * SNAP_STEP
        return if (abs(degrees - nearest) <= threshold) DesignValidator.normalizeRotation(nearest) else degrees
    }

    private const val ROTATION_SNAP = 4f
    private const val SNAP_STEP = 45f
    private const val QUARTER_TURN = 90f
}
