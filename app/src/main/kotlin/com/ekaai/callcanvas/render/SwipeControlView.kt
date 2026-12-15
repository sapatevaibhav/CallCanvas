package com.ekaai.callcanvas.render

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper
import com.ekaai.callcanvas.design.CallAction
import com.ekaai.callcanvas.design.ElementContent
import com.ekaai.callcanvas.design.IconIds
import com.ekaai.callcanvas.design.SwipeOrientation
import org.fossify.phone.R
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * Track or 360-degree radial pad with a draggable handle that answers or rejects the call. Screen reader users get
 * two virtual buttons instead, so the call can always be handled with taps.
 */
@SuppressLint("ViewConstructor")
@Suppress("TooManyFunctions")
class SwipeControlView(context: Context) : View(context) {
    private var swipe = ElementContent.SwipeControl()
    private var interactive = false
    private var animated = false
    private var linearTracker: SwipeTracker? = null
    private var radialTracker: RadialSwipeTracker? = null
    private var shownOffsetX = 0f
    private var shownOffsetY = 0f
    private var idlePhase = 0f
    private var idleAnimator: ValueAnimator? = null
    private var settleAnimator: ValueAnimator? = null
    private var lastHintAction: CallAction? = null
    private var done = false
    private val track = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handle = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val rect = RectF()
    private val arcRect = RectF()
    private val handleIcon by lazy { ContextCompat.getDrawable(context, Icons.drawableRes(IconIds.CALL))?.mutate() }
    private var answerIcon = ContextCompat.getDrawable(context, Icons.drawableRes(IconIds.CALL))?.mutate()
    private var rejectIcon = ContextCompat.getDrawable(context, Icons.drawableRes(IconIds.CALL_END))?.mutate()
    private val accessibilityHelper = SwipeAccessibilityHelper()
    var visualWidth = 0
    var visualHeight = 0
    var onAction: ((CallAction) -> Unit)? = null

    init {
        ViewCompat.setAccessibilityDelegate(this, accessibilityHelper)
    }

    fun bind(swipe: ElementContent.SwipeControl, interactive: Boolean, animated: Boolean) {
        if (swipe.answerIcon != this.swipe.answerIcon) answerIcon = ContextCompat.getDrawable(
            context,
            Icons.drawableRes(swipe.answerIcon),
        )?.mutate()
        if (swipe.rejectIcon != this.swipe.rejectIcon) rejectIcon = ContextCompat.getDrawable(
            context,
            Icons.drawableRes(swipe.rejectIcon),
        )?.mutate()
        this.swipe = swipe
        this.interactive = interactive
        this.animated = animated
        isFocusable = interactive
        contentDescription = context.getString(
            when (swipe.orientation) {
                SwipeOrientation.HORIZONTAL -> R.string.cc_swipe_horizontal_description
                SwipeOrientation.VERTICAL -> R.string.cc_swipe_vertical_description
                SwipeOrientation.RADIAL -> R.string.cc_swipe_radial_description
            },
        )
        linearTracker = null
        radialTracker = null
        updateIdleAnimation()
        invalidate()
    }

    private val isHorizontal get() = swipe.orientation == SwipeOrientation.HORIZONTAL
    private val isRadial get() = swipe.orientation == SwipeOrientation.RADIAL
    private val vw get() = (if (visualWidth > 0) visualWidth else width).toFloat()
    private val vh get() = (if (visualHeight > 0) visualHeight else height).toFloat()
    private val radialDiameter get() = min(vw, vh)
    private val length get() = if (isHorizontal) vw else vh
    private val thickness get() = if (isHorizontal) vh else vw
    private val handleRadius
        get() = if (isRadial) radialDiameter * RADIAL_HANDLE_SCALE / 2f else thickness * HANDLE_SCALE / 2f
    private val travel
        get() = if (isRadial) {
            (radialDiameter / 2f - handleRadius).coerceAtLeast(0f)
        } else {
            (length / 2f - thickness / 2f).coerceAtLeast(0f)
        }

    private fun along(x: Float, y: Float) = if (isHorizontal) x - width / 2f else height / 2f - y
    private fun cross(x: Float, y: Float) = if (isHorizontal) y - height / 2f else x - width / 2f
    private fun radialX(x: Float) = x - width / 2f
    private fun radialY(y: Float) = height / 2f - y

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive || done) return false
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> onTouchDown(event)
            MotionEvent.ACTION_MOVE -> onTouchMove(event)
            MotionEvent.ACTION_UP -> onTouchUp()
            MotionEvent.ACTION_CANCEL -> {
                linearTracker?.cancel()
                radialTracker?.cancel()
                settleTo(0f, 0f, null)
                true
            }

            else -> false
        }
    }

    private fun onTouchDown(event: MotionEvent): Boolean {
        settleAnimator?.cancel()
        val started = if (isRadial) {
            val t = RadialSwipeTracker(
                travel = travel,
                handleRadius = handleRadius * TOUCH_SLOP_SCALE,
                threshold = swipe.threshold,
                answerAtEnd = swipe.answerAtEnd,
            )
            radialTracker = t
            t.down(radialX(event.x), radialY(event.y))
        } else {
            val t = SwipeTracker(
                travel = travel,
                handleRadius = handleRadius * TOUCH_SLOP_SCALE,
                maxCrossDrift = thickness * MAX_DRIFT_SCALE,
                threshold = swipe.threshold,
                answerAtEnd = swipe.answerAtEnd,
            )
            linearTracker = t
            t.down(along(event.x, event.y), cross(event.x, event.y))
        }
        if (!started) return false
        parent?.requestDisallowInterceptTouchEvent(true)
        lastHintAction = null
        invalidate()
        return true
    }

    private fun onTouchMove(event: MotionEvent): Boolean {
        val hint = if (isRadial) onRadialMove(event) else onLinearMove(event)
        if (hint != null && hint != lastHintAction) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        lastHintAction = hint
        invalidate()
        return true
    }

    private fun onRadialMove(event: MotionEvent): CallAction? {
        val t = radialTracker ?: return null
        t.move(radialX(event.x), radialY(event.y))
        if (!t.isDragging) {
            settleTo(0f, 0f, null)
            return null
        }
        val tr = travel.coerceAtLeast(1f)
        shownOffsetX = (t.offsetX / tr).coerceIn(-1f, 1f)
        shownOffsetY = (t.offsetY / tr).coerceIn(-1f, 1f)
        return t.actionFor()
    }

    private fun onLinearMove(event: MotionEvent): CallAction? {
        val t = linearTracker ?: return null
        t.move(along(event.x, event.y), cross(event.x, event.y))
        if (!t.isDragging) {
            settleTo(0f, 0f, null)
            return null
        }
        shownOffsetX = if (isHorizontal) t.progress else 0f
        shownOffsetY = if (isHorizontal) 0f else t.progress
        return t.actionFor(t.progress)
    }

    private fun onTouchUp(): Boolean {
        if (isRadial) {
            val t = radialTracker ?: return false
            val action = t.up()
            if (action != null) {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                val dist = hypot(shownOffsetX, shownOffsetY).coerceAtLeast(MIN_LEN)
                settleTo(shownOffsetX / dist, shownOffsetY / dist, action)
            } else {
                settleTo(0f, 0f, null)
            }
            return true
        }
        val t = linearTracker ?: return false
        val action = t.up()
        if (action != null) {
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            val sign = if (t.progress > 0f) 1f else -1f
            settleTo(if (isHorizontal) sign else 0f, if (isHorizontal) 0f else sign, action)
        } else {
            settleTo(0f, 0f, null)
        }
        return true
    }

    private fun settleTo(targetX: Float, targetY: Float, action: CallAction?) {
        settleAnimator?.cancel()
        if (action != null) done = true
        val startX = shownOffsetX
        val startY = shownOffsetY
        settleAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (action != null) TRIGGER_MS else SPRING_MS
            interpolator = if (action != null) DecelerateInterpolator() else OvershootInterpolator()
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                shownOffsetX = startX + (targetX - startX) * f
                shownOffsetY = startY + (targetY - startY) * f
                invalidate()
            }
            start()
        }
        action?.let { trigger(it) }
    }

    private fun trigger(action: CallAction) {
        done = true
        onAction?.invoke(action)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateIdleAnimation()
    }

    override fun onDetachedFromWindow() {
        idleAnimator?.cancel()
        idleAnimator = null
        settleAnimator?.cancel()
        super.onDetachedFromWindow()
    }

    private fun updateIdleAnimation() {
        if (animated && interactive && isAttachedToWindow) {
            if (idleAnimator == null) {
                idleAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = IDLE_MS
                    repeatCount = ValueAnimator.INFINITE
                    repeatMode = ValueAnimator.REVERSE
                    addUpdateListener { idlePhase = it.animatedValue as Float; invalidate() }
                    start()
                }
            }
        } else {
            idleAnimator?.cancel()
            idleAnimator = null
            idlePhase = 0f
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (vw <= 0f || vh <= 0f) return
        if (isRadial) {
            drawRadial(canvas)
        } else {
            drawLinear(canvas)
        }
    }

    private fun drawRadial(canvas: Canvas) {
        val cx0 = width / 2f
        val cy0 = height / 2f
        val outerR = radialDiameter / 2f
        val normDist = hypot(shownOffsetX, shownOffsetY).coerceIn(0f, 1f)
        val sign = radialDirectionSign(shownOffsetX, shownOffsetY)
        val hasDirection = sign != 0 && normDist > 0f
        val side = sideColor(sign > 0)
        val baseRingColor = if (hasDirection) {
            ColorUtils.blendARGB(swipe.trackColor, side, normDist * RADIAL_RING_TINT)
        } else {
            swipe.trackColor
        }
        val dragging = radialTracker?.isDragging == true
        val ringBreath = if (dragging) 0f else idlePhase * RADIAL_BREATH
        val rings = floatArrayOf(1f, RADIAL_MID_RING, RADIAL_INNER_RING)
        rings.forEachIndexed { index, scale ->
            track.color = baseRingColor
            val pulseScale = scale * (1f + ringBreath * (index + 1) / rings.size)
            canvas.drawCircle(cx0, cy0, (outerR * pulseScale).coerceAtMost(outerR), track)
        }

        if (swipe.showHints) {
            val endAlpha = radialHintAlpha(normDist, sign, end = true)
            val startAlpha = radialHintAlpha(normDist, sign, end = false)
            drawHint(canvas, end = true, alpha = endAlpha)
            drawHint(canvas, end = false, alpha = startAlpha)
        }

        val cx = cx0 + shownOffsetX * travel
        val cy = cy0 - shownOffsetY * travel
        val breathing = if (dragging) 1f else 1f + idlePhase * IDLE_SCALE
        val r = handleRadius * breathing
        val action = radialTracker?.actionFor(shownOffsetX * travel, shownOffsetY * travel)
        handle.color = when {
            !hasDirection -> swipe.handleColor
            action != null -> side
            else -> ColorUtils.blendARGB(swipe.handleColor, side, normDist)
        }
        drawHandle(canvas, cx, cy, r, normDist, hasDirection && (sign > 0) != swipe.answerAtEnd)
    }

    private fun drawLinear(canvas: Canvas) {
        val left = (width - vw) / 2f
        val top = (height - vh) / 2f
        rect.set(left, top, left + vw, top + vh)
        val radius = thickness / 2f
        val progress = if (isHorizontal) shownOffsetX else shownOffsetY
        val action = linearTracker?.actionFor(progress)

        track.color = when {
            progress == 0f -> swipe.trackColor
            else -> ColorUtils.blendARGB(swipe.trackColor, sideColor(progress > 0f), abs(progress) * TRACK_TINT)
        }
        canvas.drawRoundRect(rect, radius, radius, track)
        if (swipe.endArcs && isHorizontal) drawHorizontalEndArcs(canvas, left, top)

        if (swipe.showHints) {
            drawHint(canvas, end = true, alpha = hintAlpha(progress, end = true))
            drawHint(canvas, end = false, alpha = hintAlpha(progress, end = false))
        }

        val offset = progress * travel
        val cx = if (isHorizontal) width / 2f + offset else width / 2f
        val cy = if (isHorizontal) height / 2f else height / 2f - offset
        val breathing = if (linearTracker?.isDragging == true) 1f else 1f + idlePhase * IDLE_SCALE
        val r = handleRadius * breathing
        val side = sideColor(progress > 0f)
        handle.color = if (action != null) side else ColorUtils.blendARGB(swipe.handleColor, side, abs(progress))
        drawHandle(canvas, cx, cy, r, abs(progress), (progress > 0f) != swipe.answerAtEnd && progress != 0f)
    }

    private fun drawHorizontalEndArcs(canvas: Canvas, left: Float, top: Float) {
        val stroke = resources.displayMetrics.density * END_ARC_DP
        val half = stroke / 2f
        ringPaint.strokeWidth = stroke
        ringPaint.color = sideColor(false)
        arcRect.set(left + half, top + half, left + vh - half, top + vh - half)
        canvas.drawArc(arcRect, END_ARC_LEFT_START, END_ARC_SWEEP, false, ringPaint)

        ringPaint.color = sideColor(true)
        arcRect.set(left + vw - vh + half, top + half, left + vw - half, top + vh - half)
        canvas.drawArc(arcRect, END_ARC_RIGHT_START, END_ARC_SWEEP, false, ringPaint)
    }

    private fun drawHandle(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        tintFraction: Float,
        rejectSide: Boolean,
    ) {
        if (swipe.handleRingColor.isVisibleColor()) {
            val stroke = resources.displayMetrics.density * HANDLE_RING_DP
            val innerR = (r * HANDLE_RING_INNER_SCALE).coerceAtLeast(1f)
            canvas.drawCircle(cx, cy, innerR, handle)
            ringPaint.strokeWidth = stroke
            ringPaint.color = swipe.handleRingColor
            canvas.drawCircle(cx, cy, r - stroke / 2f, ringPaint)
        } else {
            canvas.drawCircle(cx, cy, r, handle)
        }
        val showRestingIcon = swipe.handleIconColor.isVisibleColor()
        if (tintFraction == 0f && !showRestingIcon) return
        handleIcon?.let { icon ->
            val half = (r * HANDLE_ICON_SCALE).toInt()
            icon.setBounds(cx.toInt() - half, cy.toInt() - half, cx.toInt() + half, cy.toInt() + half)
            icon.setTint(if (tintFraction == 0f) swipe.handleIconColor else Color.WHITE)
            canvas.save()
            // The handset tilts towards hang-up while dragging to the reject side.
            if (rejectSide) canvas.rotate(tintFraction * HANDSET_TILT, cx, cy)
            icon.draw(canvas)
            canvas.restore()
        }
    }

    private fun radialDirectionSign(dx: Float, dy: Float): Int {
        val dist = hypot(dx, dy)
        if (dist <= 0f) return 0
        val projection = dx + dy
        return when {
            projection > dist * RADIAL_DIAGONAL_DEADZONE -> 1
            projection < -dist * RADIAL_DIAGONAL_DEADZONE -> -1
            else -> 0
        }
    }

    private fun radialHintAlpha(normDist: Float, sign: Int, end: Boolean): Float {
        val active = (end && sign > 0) || (!end && sign < 0)
        val towards = if (active) normDist else 0f
        return (HINT_BASE_ALPHA + towards * (1f - HINT_BASE_ALPHA)).coerceIn(0f, 1f)
    }

    private fun sideColor(end: Boolean) = if (end == swipe.answerAtEnd) swipe.answerColor else swipe.rejectColor

    private fun hintAlpha(progress: Float, end: Boolean): Float {
        val towards = if (end) progress.coerceAtLeast(0f) else (-progress).coerceAtLeast(0f)
        return (HINT_BASE_ALPHA + towards * (1f - HINT_BASE_ALPHA)).coerceIn(0f, 1f)
    }

    private fun drawHint(canvas: Canvas, end: Boolean, alpha: Float) {
        val answer = end == swipe.answerAtEnd
        val icon = (if (answer) answerIcon else rejectIcon) ?: return
        val size = if (isRadial) radialDiameter * RADIAL_HINT_SCALE else thickness * HINT_SCALE
        val inset = if (isRadial) 0f else thickness / 2f
        val (cx, cy) = hintCenter(end, inset)
        val half = (size / 2f).toInt()
        icon.setBounds(cx.toInt() - half, cy.toInt() - half, cx.toInt() + half, cy.toInt() + half)
        val color = if (answer) swipe.answerColor else swipe.rejectColor
        icon.setTint(ColorUtils.setAlphaComponent(color, (alpha * MAX_ALPHA).toInt()))
        icon.draw(canvas)
    }

    private fun hintCenter(end: Boolean, inset: Float): Pair<Float, Float> = when {
        isRadial -> {
            val offset = (radialDiameter / 2f) * RADIAL_HINT_OFFSET
            val sign = if (end) 1f else -1f
            (width / 2f + sign * offset) to (height / 2f - sign * offset)
        }

        isHorizontal -> {
            val x = if (end) width / 2f + vw / 2f - inset else width / 2f - vw / 2f + inset
            x to height / 2f
        }

        else -> {
            val y = if (end) height / 2f - vh / 2f + inset else height / 2f + vh / 2f - inset
            width / 2f to y
        }
    }

    override fun dispatchHoverEvent(event: MotionEvent) =
        accessibilityHelper.dispatchHoverEvent(event) || super.dispatchHoverEvent(event)

    /** Virtual answer and decline buttons at the track ends (or radial halves) for TalkBack and switch access. */
    private inner class SwipeAccessibilityHelper : ExploreByTouchHelper(this@SwipeControlView) {
        private val bounds = Rect()

        private fun actionForId(id: Int) = if (id == ANSWER_ID) CallAction.ANSWER else CallAction.REJECT

        private fun endForAction(action: CallAction) = (action == CallAction.ANSWER) == swipe.answerAtEnd

        override fun getVirtualViewAt(x: Float, y: Float): Int {
            if (!interactive) return INVALID_ID
            val end = if (isRadial) (radialX(x) + radialY(y)) > 0f else along(x, y) > 0f
            return if (end == swipe.answerAtEnd) ANSWER_ID else REJECT_ID
        }

        override fun getVisibleVirtualViews(virtualViewIds: MutableList<Int>) {
            if (interactive) {
                virtualViewIds.add(ANSWER_ID)
                virtualViewIds.add(REJECT_ID)
            }
        }

        override fun onPopulateNodeForVirtualView(virtualViewId: Int, node: AccessibilityNodeInfoCompat) {
            val action = actionForId(virtualViewId)
            node.contentDescription = context.getString(
                if (action == CallAction.ANSWER) R.string.cc_answer else R.string.cc_decline,
            )
            node.className = android.widget.Button::class.java.name
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
            val end = endForAction(action)
            val size = min(width, height)
            val (cx, cy) = hintCenter(end, thickness / 2f)
            bounds.set(
                (cx - size / 2f).toInt(),
                (cy - size / 2f).toInt(),
                (cx + size / 2f).toInt(),
                (cy + size / 2f).toInt(),
            )
            val visible = bounds.intersect(0, 0, width, height)
            if (!visible || bounds.isEmpty) bounds.set(0, 0, width.coerceAtLeast(1), height.coerceAtLeast(1))
            @Suppress("DEPRECATION")
            node.setBoundsInParent(bounds)
        }

        override fun onPerformActionForVirtualView(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean {
            if (action != AccessibilityNodeInfoCompat.ACTION_CLICK || !interactive || done) return false
            val callAction = actionForId(virtualViewId)
            val sign = if (endForAction(callAction)) 1f else -1f
            when {
                isRadial -> settleTo(sign * RADIAL_DIAG_UNIT, sign * RADIAL_DIAG_UNIT, callAction)
                isHorizontal -> settleTo(sign, 0f, callAction)
                else -> settleTo(0f, sign, callAction)
            }
            return true
        }
    }

    companion object {
        private const val ANSWER_ID = 0
        private const val REJECT_ID = 1
        private const val HANDLE_SCALE = 0.84f
        private const val RADIAL_HANDLE_SCALE = 0.33f
        private const val RADIAL_MID_RING = 0.72f
        private const val RADIAL_INNER_RING = 0.48f
        private const val RADIAL_BREATH = 0.035f
        private const val RADIAL_RING_TINT = 0.38f
        private const val RADIAL_HINT_SCALE = 0.12f
        private const val RADIAL_HINT_OFFSET = 0.54f
        private const val RADIAL_DIAG_UNIT = 0.7071f
        private const val RADIAL_DIAGONAL_DEADZONE = 0.1f
        private const val TOUCH_SLOP_SCALE = 1.3f
        private const val MAX_DRIFT_SCALE = 2.5f
        private const val HINT_SCALE = 0.42f
        private const val HINT_BASE_ALPHA = 0.55f
        private const val TRACK_TINT = 0.6f
        private const val IDLE_SCALE = 0.06f
        private const val IDLE_MS = 900L
        private const val SPRING_MS = 320L
        private const val TRIGGER_MS = 160L
        private const val HANDSET_TILT = 135f
        private const val HANDLE_ICON_SCALE = 0.9f
        private const val HANDLE_RING_DP = 1.8f
        private const val HANDLE_RING_INNER_SCALE = 0.84f
        private const val END_ARC_DP = 2.2f
        private const val END_ARC_LEFT_START = 115f
        private const val END_ARC_RIGHT_START = -65f
        private const val END_ARC_SWEEP = 130f
        private const val MIN_LEN = 1e-4f
        private const val MAX_ALPHA = 255
    }
}
