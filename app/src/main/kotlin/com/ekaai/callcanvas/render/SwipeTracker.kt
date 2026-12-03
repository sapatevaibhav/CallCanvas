package com.ekaai.callcanvas.render

import com.ekaai.callcanvas.design.CallAction
import kotlin.math.abs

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
