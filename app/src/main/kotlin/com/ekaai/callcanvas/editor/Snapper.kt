package com.ekaai.callcanvas.editor

import com.ekaai.callcanvas.design.Frame
import kotlin.math.abs

/** Guide lines are normalised canvas positions. */
data class SnapResult(val frame: Frame, val verticalGuides: List<Float>, val horizontalGuides: List<Float>)

/**
 * Snaps a moving frame's edges and centre to the canvas edges and centre lines and to other elements.
 * [thresholdPx] is in canvas pixels so snapping feels the same at every zoom level.
 */
class Snapper(private val thresholdPx: Float) {

    fun snapMove(frame: Frame, others: List<Frame>, w: Float, h: Float): SnapResult {
        val xTargets = CANVAS_LINES + others.flatMap { listOf(it.x, it.centerX, it.right) }
        val yTargets = CANVAS_LINES + others.flatMap { listOf(it.y, it.centerY, it.bottom) }
        val dx = bestOffset(listOf(frame.x, frame.centerX, frame.right), xTargets, w)
        val dy = bestOffset(listOf(frame.y, frame.centerY, frame.bottom), yTargets, h)
        val snapped = frame.offset(dx ?: 0f, dy ?: 0f)
        val vGuides = if (dx != null) matches(
            listOf(snapped.x, snapped.centerX, snapped.right),
            xTargets,
        ) else emptyList()
        val hGuides = if (dy != null) matches(
            listOf(snapped.y, snapped.centerY, snapped.bottom),
            yTargets,
        ) else emptyList()
        return SnapResult(snapped, vGuides, hGuides)
    }

    /** Smallest offset within the threshold that aligns one of [points] to one of [targets], or null. */
    private fun bestOffset(points: List<Float>, targets: List<Float>, size: Float): Float? {
        var best: Float? = null
        for (p in points) {
            for (t in targets) {
                val diff = t - p
                if (abs(diff * size) <= thresholdPx && (best == null || abs(diff) < abs(best))) best = diff
            }
        }
        return best
    }

    private fun matches(points: List<Float>, targets: List<Float>) =
        targets.filter { t -> points.any { abs(it - t) < EPSILON } }.distinct()

    companion object {
        private const val EPSILON = 1e-4f

        /** Canvas edges and centre line. */
        private val CANVAS_LINES = listOf(0f, 0.5f, 1f)
    }
}
