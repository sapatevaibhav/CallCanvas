package com.ekaai.callcanvas.render

import com.ekaai.callcanvas.design.CallAction
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Pure gesture logic for swipe controls, independent of Android views so it can be unit tested.
 *
 * Coordinates are along the control axis, with positive values towards the "end" (right or up). A gesture must
 * start on the handle, an action only fires when the handle is released past [threshold], and drifting far off the
 * track or a cancel event springs the handle back.
 */
class SwipeTracker(
    /** Distance from the centre to the furthest handle position. */
    private val travel: Float,
    /** Radius around the handle centre that accepts a touch down. */
    private val handleRadius: Float,
    /** Allowed distance away from the track before the gesture is abandoned. */
    private val maxCrossDrift: Float,
    private val threshold: Float,
    private val answerAtEnd: Boolean,
) {
    var progress = 0f
        private set
    var isDragging = false
        private set

    private var downAlong = 0f

    /** Returns true if the touch started on the handle and the gesture is now tracked. */
    fun down(along: Float, cross: Float): Boolean {
        progress = 0f
        isDragging = abs(along) <= handleRadius && abs(cross) <= handleRadius
        downAlong = along
        return isDragging
    }

    fun move(along: Float, cross: Float) {
        if (!isDragging) return
        if (abs(cross) > maxCrossDrift) {
            cancel()
            return
        }
        progress = if (travel <= 0f) 0f else ((along - downAlong) / travel).coerceIn(-1f, 1f)
    }

    /** Finishes the gesture and returns the triggered action, or null if the handle should spring back. */
    fun up(): CallAction? {
        if (!isDragging) return null
        isDragging = false
        val result = actionFor(progress)
        if (result == null) progress = 0f
        return result
    }

    fun cancel() {
        isDragging = false
        progress = 0f
    }

    /** Action the handle would trigger if released now. */
    fun actionFor(value: Float): CallAction? = when {
        value >= threshold -> if (answerAtEnd) CallAction.ANSWER else CallAction.REJECT
        value <= -threshold -> if (answerAtEnd) CallAction.REJECT else CallAction.ANSWER
        else -> null
    }
}

/**
 * Pure 2D gesture logic for 360-degree radial swipe controls, independent of Android views so it can be unit tested.
 *
 * Coordinates are centred on the control with +x right and +y up. A gesture must start on the centre handle,
 * dragging past [threshold] of [travel] towards top/right (x + y > 0) triggers end (answer when [answerAtEnd] is
 * true), and towards down/left (x + y < 0) triggers start (reject when [answerAtEnd] is true).
 */
class RadialSwipeTracker(
    private val travel: Float,
    private val handleRadius: Float,
    private val threshold: Float,
    private val answerAtEnd: Boolean,
) {
    var offsetX = 0f
        private set
    var offsetY = 0f
        private set
    var isDragging = false
        private set

    private var downX = 0f
    private var downY = 0f

    /** Normalised distance from centre in [0, 1]. */
    val progress: Float
        get() = if (travel <= 0f) 0f else (hypot(offsetX, offsetY) / travel).coerceIn(0f, 1f)

    /** Returns true if the touch started on the centre handle and the gesture is now tracked. */
    fun down(x: Float, y: Float): Boolean {
        offsetX = 0f
        offsetY = 0f
        isDragging = hypot(x, y) <= handleRadius
        downX = x
        downY = y
        return isDragging
    }

    fun move(x: Float, y: Float) {
        if (!isDragging) return
        if (travel <= 0f) {
            offsetX = 0f
            offsetY = 0f
            return
        }
        val dx = x - downX
        val dy = y - downY
        val dist = hypot(dx, dy)
        if (dist > travel) {
            val scale = travel / dist
            offsetX = dx * scale
            offsetY = dy * scale
        } else {
            offsetX = dx
            offsetY = dy
        }
    }

    /** Finishes the gesture and returns the triggered action, or null if the handle should spring back. */
    fun up(): CallAction? {
        if (!isDragging) return null
        isDragging = false
        val result = actionFor(offsetX, offsetY)
        if (result == null) {
            offsetX = 0f
            offsetY = 0f
        }
        return result
    }

    fun cancel() {
        isDragging = false
        offsetX = 0f
        offsetY = 0f
    }

    /** Returns +1 for top/right half-plane, -1 for down/left half-plane, or 0 near the neutral anti-diagonal. */
    fun directionSign(dx: Float = offsetX, dy: Float = offsetY): Int {
        val dist = hypot(dx, dy)
        if (dist <= 0f) return 0
        val projection = dx + dy
        return when {
            projection > dist * DIAGONAL_DEADZONE -> 1
            projection < -dist * DIAGONAL_DEADZONE -> -1
            else -> 0
        }
    }

    /** Action the handle would trigger if released at ([dx], [dy]). */
    fun actionFor(dx: Float = offsetX, dy: Float = offsetY): CallAction? {
        if (travel <= 0f) return null
        val normDist = hypot(dx, dy) / travel
        if (normDist < threshold) return null
        return when (directionSign(dx, dy)) {
            1 -> if (answerAtEnd) CallAction.ANSWER else CallAction.REJECT
            -1 -> if (answerAtEnd) CallAction.REJECT else CallAction.ANSWER
            else -> null
        }
    }

    companion object {
        private const val DIAGONAL_DEADZONE = 0.1f
    }
}
