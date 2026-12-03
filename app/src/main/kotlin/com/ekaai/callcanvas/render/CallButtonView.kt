package com.ekaai.callcanvas.render

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import androidx.core.content.ContextCompat
import com.ekaai.callcanvas.design.ButtonShape
import com.ekaai.callcanvas.design.CallAction
import com.ekaai.callcanvas.design.ElementContent
import com.ekaai.callcanvas.design.FontFamilyId
import org.fossify.phone.R
import kotlin.math.min

/**
 * Tap control for answering or rejecting. The view can be larger than the visual so the touch target stays at least
 * 48dp; the visual is drawn centred at [visualWidth] by [visualHeight].
 */
@SuppressLint("ViewConstructor")
@Suppress("TooManyFunctions")
class CallButtonView(context: Context) : View(context) {
    private var button = ElementContent.CallButton(CallAction.ANSWER)
    private var icon: Drawable? = null
    private var animate = false
    private var pulse = 0f
    private var pulseAnimator: ValueAnimator? = null
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG)
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val rect = RectF()
    var visualWidth = 0
    var visualHeight = 0
    var onAction: ((CallAction) -> Unit)? = null

    val action get() = button.action

    fun bind(button: ElementContent.CallButton, interactive: Boolean, animated: Boolean) {
        if (this.button.style.icon != button.style.icon || icon == null) {
            icon = ContextCompat.getDrawable(context, Icons.drawableRes(button.style.icon))?.mutate()
        }
        this.button = button
        isClickable = interactive
        isFocusable = interactive
        contentDescription = button.style.label.ifBlank {
            context.getString(if (button.action == CallAction.ANSWER) R.string.cc_answer else R.string.cc_decline)
        }
        animate = animated && button.style.pulse
        updatePulse()
        invalidate()
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun performClick(): Boolean {
        super.performClick()
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        onAction?.invoke(button.action)
        return true
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isClickable) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> animatePress(PRESSED_SCALE)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> animatePress(1f)
        }
        return super.onTouchEvent(event)
    }

    private fun animatePress(scale: Float) = animate().scaleX(scale).scaleY(scale).setDuration(PRESS_MS).start()

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updatePulse()
    }

    override fun onDetachedFromWindow() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        super.onDetachedFromWindow()
    }

    private fun updatePulse() {
        if (animate && isAttachedToWindow) {
            if (pulseAnimator == null) {
                pulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = PULSE_MS
                    repeatCount = ValueAnimator.INFINITE
                    addUpdateListener { pulse = it.animatedValue as Float; invalidate() }
                    start()
                }
            }
        } else {
            pulseAnimator?.cancel()
            pulseAnimator = null
            pulse = 0f
        }
    }

    override fun onDraw(canvas: Canvas) {
        val vw = (if (visualWidth > 0) visualWidth else width).toFloat()
        val vh = (if (visualHeight > 0) visualHeight else height).toFloat()
        if (vw <= 0f || vh <= 0f) return
        val left = (width - vw) / 2f
        val top = (height - vh) / 2f
        val style = button.style
        val hasLabel = style.label.isNotBlank()

        if (style.shape == ButtonShape.CIRCLE) {
            val circleArea = if (hasLabel) vh * CIRCLE_AREA else vh
            val d = min(vw, circleArea) * (1f - PULSE_MARGIN)
            val cx = width / 2f
            val cy = top + circleArea / 2f
            if (pulse > 0f) {
                ring.color = style.backgroundColor
                ring.alpha = ((1f - pulse) * PULSE_ALPHA).toInt()
                canvas.drawCircle(cx, cy, d / 2f * (1f + pulse * PULSE_MARGIN / (1f - PULSE_MARGIN)), ring)
            }
            fill.color = style.backgroundColor
            canvas.drawCircle(cx, cy, d / 2f, fill)
            drawBorderCircle(canvas, cx, cy, d)
            drawIcon(canvas, cx, cy, d * ICON_SCALE)
            if (hasLabel) {
                val labelTop = top + circleArea
                val labelHeight = vh - circleArea
                drawLabel(
                    canvas,
                    style.label,
                    cx,
                    labelTop + labelHeight / 2f,
                    labelHeight * LABEL_SCALE,
                    vw,
                    style.labelColor,
                )
            }
        } else {
            rect.set(left, top, left + vw, top + vh)
            val radius = if (style.shape == ButtonShape.PILL) vh / 2f else vh * ROUNDED_RADIUS
            fill.color = style.backgroundColor
            canvas.drawRoundRect(rect, radius, radius, fill)
            if (style.borderColor.isVisibleColor()) {
                border.color = style.borderColor
                border.strokeWidth = resources.displayMetrics.density * BORDER_DP
                canvas.drawRoundRect(rect, radius, radius, border)
            }
            val iconSize = vh * PILL_ICON_SCALE
            if (hasLabel) {
                labelPaint.textSize = vh * PILL_TEXT_SCALE
                val textWidth = labelPaint.measureText(style.label)
                val gap = vh * PILL_GAP_SCALE
                val total = iconSize + gap + textWidth
                val startX = rect.centerX() - total / 2f
                drawIcon(canvas, startX + iconSize / 2f, rect.centerY(), iconSize)
                drawLabel(
                    canvas,
                    style.label,
                    startX + iconSize + gap + textWidth / 2f,
                    rect.centerY(),
                    vh * PILL_TEXT_SCALE,
                    vw,
                    style.labelColor,
                )
            } else {
                drawIcon(canvas, rect.centerX(), rect.centerY(), iconSize)
            }
        }
    }

    private fun drawBorderCircle(canvas: Canvas, cx: Float, cy: Float, d: Float) {
        val color = button.style.borderColor
        if (!color.isVisibleColor()) return
        border.color = color
        border.strokeWidth = d * CIRCLE_BORDER_SCALE
        canvas.drawCircle(cx, cy, d / 2f - border.strokeWidth / 2f, border)
    }

    private fun drawIcon(canvas: Canvas, cx: Float, cy: Float, size: Float) {
        val drawable = icon ?: return
        val half = (size / 2f).toInt()
        drawable.setBounds(cx.toInt() - half, cy.toInt() - half, cx.toInt() + half, cy.toInt() + half)
        drawable.setTint(button.style.iconColor)
        drawable.draw(canvas)
    }

    private fun drawLabel(
        canvas: Canvas,
        text: String,
        cx: Float,
        cy: Float,
        size: Float,
        maxWidth: Float,
        color: Int,
    ) {
        labelPaint.typeface = Fonts.typeface(context, FontFamilyId.GOEIST, Fonts.MEDIUM_WEIGHT, false)
        labelPaint.color = color
        labelPaint.textSize = size
        val measured = labelPaint.measureText(text)
        if (measured > maxWidth) labelPaint.textSize = size * maxWidth / measured
        canvas.drawText(text, cx, cy - (labelPaint.descent() + labelPaint.ascent()) / 2f, labelPaint)
    }

    companion object {
        private const val CIRCLE_AREA = 0.74f
        private const val LABEL_SCALE = 0.62f
        private const val ROUNDED_RADIUS = 0.25f
        private const val BORDER_DP = 1.5f
        private const val PILL_ICON_SCALE = 0.5f
        private const val PILL_TEXT_SCALE = 0.34f
        private const val PILL_GAP_SCALE = 0.2f
        private const val CIRCLE_BORDER_SCALE = 0.04f
        private const val ICON_SCALE = 0.42f
        private const val PULSE_MARGIN = 0.18f
        private const val PULSE_ALPHA = 110
        private const val PULSE_MS = 1400L
        private const val PRESS_MS = 90L
        private const val PRESSED_SCALE = 0.93f
    }
}
