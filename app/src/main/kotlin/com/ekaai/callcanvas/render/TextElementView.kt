package com.ekaai.callcanvas.render

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.view.View
import com.ekaai.callcanvas.design.TextAlign
import com.ekaai.callcanvas.design.TextStyle
import java.util.Locale

/** Draws text with a StaticLayout so stroke, shadow and shrink-to-fit behave the same everywhere. */
@SuppressLint("ViewConstructor")
class TextElementView(context: Context) : View(context) {
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private var text = ""
    private var style = TextStyle()
    private var canvasWidth = 0
    private var layout: StaticLayout? = null
    private var layoutKey: Any? = null

    fun bind(text: String, style: TextStyle) {
        if (this.text == text && this.style == style) return
        this.text = text
        this.style = style
        contentDescription = text
        invalidateLayout()
    }

    fun setCanvasWidth(width: Int) {
        if (width == canvasWidth) return
        canvasWidth = width
        invalidateLayout()
    }

    private fun invalidateLayout() {
        layout = null
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layout = null
    }

    override fun onDraw(canvas: Canvas) {
        val textLayout = obtainLayout() ?: return
        val top = ((height - textLayout.height) / 2f).coerceAtLeast(0f)
        canvas.save()
        canvas.clipRect(0, 0, width, height)
        canvas.translate(0f, top)
        val fontSize = paint.textSize
        if (style.strokeWidth > 0f && style.strokeColor.isVisibleColor()) {
            paint.clearShadowLayer()
            paint.style = Paint.Style.STROKE
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeWidth = style.strokeWidth * fontSize
            paint.color = style.strokeColor
            textLayout.draw(canvas)
        }
        paint.style = Paint.Style.FILL
        paint.color = style.color
        if (style.shadowRadius > 0f && style.shadowColor.isVisibleColor()) {
            paint.setShadowLayer(
                style.shadowRadius * fontSize,
                style.shadowDx * fontSize,
                style.shadowDy * fontSize,
                style.shadowColor,
            )
        } else {
            paint.clearShadowLayer()
        }
        textLayout.draw(canvas)
        canvas.restore()
    }

    private fun obtainLayout(): StaticLayout? {
        val hasSize = width > 0 && height > 0 && canvasWidth > 0
        if (!hasSize || text.isEmpty()) return null
        val key = Triple(width, height, canvasWidth)
        layout?.let { if (layoutKey == key) return it }

        val shown = if (style.allCaps) text.uppercase(Locale.getDefault()) else text
        paint.typeface = Fonts.typeface(context, style.font, style.weight, style.italic)
        paint.letterSpacing = style.letterSpacing
        val target = style.size * canvasWidth
        var size = target
        var result: StaticLayout
        // Shrink until the text fits the frame, down to a floor so it never becomes unreadable.
        do {
            paint.textSize = size
            result = build(shown, width)
            if (result.height <= height) break
            size *= SHRINK_STEP
        } while (size > target * MIN_SCALE)
        layout = result
        layoutKey = key
        return result
    }

    private fun build(text: String, width: Int): StaticLayout {
        val alignment = when (style.align) {
            TextAlign.START -> Layout.Alignment.ALIGN_NORMAL
            TextAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
            TextAlign.END -> Layout.Alignment.ALIGN_OPPOSITE
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(alignment)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
            .setLineSpacing(0f, style.lineHeight)
            .setIncludePad(true)
            .build()
    }

    companion object {
        private const val SHRINK_STEP = 0.92f
        private const val MIN_SCALE = 0.35f
    }
}
