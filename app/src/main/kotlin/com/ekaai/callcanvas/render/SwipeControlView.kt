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
import kotlin.math.min

/**
 * Track with a draggable handle that answers or rejects the call. Screen reader users get two virtual buttons at the
 * track ends instead, so the call can always be handled with taps.
 */
@SuppressLint("ViewConstructor")
@Suppress("TooManyFunctions")
class SwipeControlView(context: Context) : View(context) {
    private var swipe = ElementContent.SwipeControl()
    private var interactive = false
    private var animated = false
    private var tracker: SwipeTracker? = null
    private var shownProgress = 0f
    private var idlePhase = 0f
    private var idleAnimator: ValueAnimator? = null
    private var settleAnimator: ValueAnimator? = null
    private var lastHintAction: CallAction? = null
    private var done = false
    private val track = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handle = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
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
            if (swipe.orientation == SwipeOrientation.HORIZONTAL) {
                R.string.cc_swipe_horizontal_description
            } else {
                R.string.cc_swipe_vertical_description
            }
        )
        tracker = null
        updateIdleAnimation()
        invalidate()
    }

    private val isHorizontal get() = swipe.orientation == SwipeOrientation.HORIZONTAL
    private val vw get() = (if (visualWidth > 0) visualWidth else width).toFloat()
    private val vh get() = (if (visualHeight > 0) visualHeight else height).toFloat()
    private val length get() = if (isHorizontal) vw else vh
    private val thickness get() = if (isHorizontal) vh else vw
    private val handleRadius get() = thickness * HANDLE_SCALE / 2f
    private val travel get() = (length / 2f - thickness / 2f).coerceAtLeast(0f)

    private fun along(x: Float, y: Float) = if (isHorizontal) x - width / 2f else height / 2f - y
    private fun cross(x: Float, y: Float) = if (isHorizontal) y - height / 2f else x - width / 2f

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!interactive || done) return false
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> onTouchDown(event)
            MotionEvent.ACTION_MOVE -> onTouchMove(event)
            MotionEvent.ACTION_UP -> onTouchUp()
            MotionEvent.ACTION_CANCEL -> {
                tracker?.cancel()
                settleTo(0f, null)
                true
            }

            else -> false
        }
    }

    private fun onTouchDown(event: MotionEvent): Boolean {
        settleAnimator?.cancel()
        val t = SwipeTracker(
            travel = travel,
            handleRadius = handleRadius * TOUCH_SLOP_SCALE,
            maxCrossDrift = thickness * MAX_DRIFT_SCALE,
            threshold = swipe.threshold,
            answerAtEnd = swipe.answerAtEnd,
        )
        tracker = t
        if (!t.down(along(event.x, event.y), cross(event.x, event.y))) return false
        parent?.requestDisallowInterceptTouchEvent(true)
        lastHintAction = null
        invalidate()
        return true
    }

    private fun onTouchMove(event: MotionEvent): Boolean {
        val t = tracker ?: return false
        t.move(along(event.x, event.y), cross(event.x, event.y))
        if (!t.isDragging) {
            settleTo(0f, null)
            return true
        }
        shownProgress = t.progress
        val hint = t.actionFor(t.progress)
        if (hint != null && hint != lastHintAction) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        lastHintAction = hint
        invalidate()
        return true
    }

    private fun onTouchUp(): Boolean {
        val t = tracker ?: return false
        val action = t.up()
        if (action != null) {
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            settleTo(if (t.progress > 0f) 1f else -1f, action)
        } else {
            settleTo(0f, null)
        }
        return true
    }

    private fun settleTo(target: Float, action: CallAction?) {
        settleAnimator?.cancel()
        if (action != null) done = true
        settleAnimator = ValueAnimator.ofFloat(shownProgress, target).apply {
            duration = if (action != null) TRIGGER_MS else SPRING_MS
            interpolator = if (action != null) DecelerateInterpolator() else OvershootInterpolator()
            addUpdateListener { shownProgress = it.animatedValue as Float; invalidate() }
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
        val left = (width - vw) / 2f
        val top = (height - vh) / 2f
        rect.set(left, top, left + vw, top + vh)
        val radius = thickness / 2f
        val progress = shownProgress
        val action = tracker?.actionFor(progress)

        track.color = when {
            progress == 0f -> swipe.trackColor
            else -> ColorUtils.blendARGB(swipe.trackColor, sideColor(progress > 0f), abs(progress) * TRACK_TINT)
        }
        canvas.drawRoundRect(rect, radius, radius, track)

        if (swipe.showHints) {
            drawHint(canvas, end = true, alpha = hintAlpha(progress, end = true))
            drawHint(canvas, end = false, alpha = hintAlpha(progress, end = false))
        }

        val offset = progress * travel
        val cx = if (isHorizontal) width / 2f + offset else width / 2f
        val cy = if (isHorizontal) height / 2f else height / 2f - offset
        val breathing = if (tracker?.isDragging == true) 1f else 1f + idlePhase * IDLE_SCALE
        val r = handleRadius * breathing
        val side = sideColor(progress > 0f)
        handle.color = if (action != null) side else ColorUtils.blendARGB(swipe.handleColor, side, abs(progress))
        canvas.drawCircle(cx, cy, r, handle)
        handleIcon?.let { icon ->
            val half = (r * HANDLE_ICON_SCALE).toInt()
            icon.setBounds(cx.toInt() - half, cy.toInt() - half, cx.toInt() + half, cy.toInt() + half)
            icon.setTint(if (progress == 0f) swipe.handleIconColor else Color.WHITE)
            canvas.save()
            // The handset tilts towards hang-up while dragging to the reject side.
            val rejectSide = (progress > 0f) != swipe.answerAtEnd
            if (rejectSide) canvas.rotate(abs(progress) * HANDSET_TILT, cx, cy)
            icon.draw(canvas)
            canvas.restore()
        }
    }

    private fun sideColor(end: Boolean) = if (end == swipe.answerAtEnd) swipe.answerColor else swipe.rejectColor

    private fun hintAlpha(progress: Float, end: Boolean): Float {
        val towards = if (end) progress.coerceAtLeast(0f) else (-progress).coerceAtLeast(0f)
        return (HINT_BASE_ALPHA + towards * (1f - HINT_BASE_ALPHA)).coerceIn(0f, 1f)
    }

    private fun drawHint(canvas: Canvas, end: Boolean, alpha: Float) {
        val answer = end == swipe.answerAtEnd
        val icon = (if (answer) answerIcon else rejectIcon) ?: return
        val size = thickness * HINT_SCALE
        val inset = thickness / 2f
        val (cx, cy) = hintCenter(end, inset)
        val half = (size / 2f).toInt()
        icon.setBounds(cx.toInt() - half, cy.toInt() - half, cx.toInt() + half, cy.toInt() + half)
        val color = if (answer) swipe.answerColor else swipe.rejectColor
        icon.setTint(ColorUtils.setAlphaComponent(color, (alpha * MAX_ALPHA).toInt()))
        icon.draw(canvas)
    }

    private fun hintCenter(end: Boolean, inset: Float): Pair<Float, Float> = if (isHorizontal) {
        val x = if (end) width / 2f + vw / 2f - inset else width / 2f - vw / 2f + inset
        x to height / 2f
    } else {
        val y = if (end) height / 2f - vh / 2f + inset else height / 2f + vh / 2f - inset
        width / 2f to y
    }

    override fun dispatchHoverEvent(event: MotionEvent) =
        accessibilityHelper.dispatchHoverEvent(event) || super.dispatchHoverEvent(event)

    /** Virtual answer and decline buttons at the track ends for TalkBack and switch access. */
    private inner class SwipeAccessibilityHelper : ExploreByTouchHelper(this@SwipeControlView) {
        private val bounds = Rect()

        private fun actionForId(id: Int) = if (id == ANSWER_ID) CallAction.ANSWER else CallAction.REJECT

        private fun endForAction(action: CallAction) = (action == CallAction.ANSWER) == swipe.answerAtEnd

        override fun getVirtualViewAt(x: Float, y: Float): Int {
            if (!interactive) return INVALID_ID
            val along = along(x, y)
            val end = along > 0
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
            settleTo(if (endForAction(callAction)) 1f else -1f, callAction)
            return true
        }
    }

    companion object {
        private const val ANSWER_ID = 0
        private const val REJECT_ID = 1
        private const val HANDLE_SCALE = 0.84f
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
        private const val MAX_ALPHA = 255
    }
}
