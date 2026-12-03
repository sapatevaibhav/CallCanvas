package com.ekaai.callcanvas.render

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.content.ContextCompat
import org.fossify.phone.R
import kotlin.math.min

/** Image view clipped to a circle or rounded rectangle, with optional border and an initials placeholder. */
@SuppressLint("ViewConstructor")
class ClippedImageView(context: Context) : AppCompatImageView(context) {
    var circle = false
        set(value) { field = value; invalidate() }

    /** Fraction of the shorter side. */
    var cornerRadius = 0f
        set(value) { field = value; invalidate() }

    var borderColor = 0
    var borderWidthFraction = 0f

    /** Shown when no image is set, e.g. a contact without a photo. */
    var placeholderColor: Int? = null
    var placeholderInitials = ""

    private val clipPath = Path()
    private val rect = RectF()
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val placeholderPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val initialsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textAlign = Paint.Align.CENTER
    }
    private val personIcon by lazy { ContextCompat.getDrawable(context, R.drawable.cc_ic_person_card)?.mutate() }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val side = min(w, h)
        if (circle) rect.set(
            (w - side) / 2f,
            (h - side) / 2f,
            (w + side) / 2f,
            (h + side) / 2f,
        ) else rect.set(0f, 0f, w, h)

        clipPath.reset()
        when {
            circle -> clipPath.addOval(rect, Path.Direction.CW)
            cornerRadius > 0f -> clipPath.addRoundRect(
                rect,
                cornerRadius * side,
                cornerRadius * side,
                Path.Direction.CW,
            )
            else -> clipPath.addRect(rect, Path.Direction.CW)
        }

        canvas.save()
        canvas.clipPath(clipPath)
        val placeholder = placeholderColor
        if (drawable == null && placeholder != null) {
            drawPlaceholder(canvas, placeholder)
        } else {
            super.onDraw(canvas)
        }
        canvas.restore()

        if (borderWidthFraction > 0f && borderColor.isVisibleColor()) {
            val bw = borderWidthFraction * side
            border.strokeWidth = bw
            border.color = borderColor
            rect.inset(bw / 2f, bw / 2f)
            if (circle) {
                canvas.drawOval(rect, border)
            } else {
                val r = (cornerRadius * side - bw / 2f).coerceAtLeast(0f)
                canvas.drawRoundRect(rect, r, r, border)
            }
        }
    }

    private fun drawPlaceholder(canvas: Canvas, color: Int) {
        placeholderPaint.color = color
        canvas.drawRect(rect, placeholderPaint)
        val side = min(rect.width(), rect.height())
        if (placeholderInitials.isNotEmpty()) {
            initialsPaint.textSize = side * INITIALS_SCALE
            initialsPaint.typeface = Fonts.typeface(
                context,
                com.ekaai.callcanvas.design.FontFamilyId.GOEIST,
                Fonts.MEDIUM_WEIGHT,
                false,
            )
            val y = rect.centerY() - (initialsPaint.descent() + initialsPaint.ascent()) / 2f
            canvas.drawText(placeholderInitials, rect.centerX(), y, initialsPaint)
        } else {
            personIcon?.let { icon ->
                val half = (side * ICON_SCALE).toInt()
                icon.setBounds(
                    rect.centerX().toInt() - half,
                    rect.centerY().toInt() - half,
                    rect.centerX().toInt() + half,
                    rect.centerY().toInt() + half,
                )
                icon.setTint(ICON_TINT)
                icon.draw(canvas)
            }
        }
    }

    companion object {
        private const val INITIALS_SCALE = 0.38f
        private const val ICON_SCALE = 0.3f
        private const val ICON_TINT = 0xE6FFFFFF.toInt()
    }
}
