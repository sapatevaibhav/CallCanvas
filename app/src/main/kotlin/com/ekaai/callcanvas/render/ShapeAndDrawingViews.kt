package com.ekaai.callcanvas.render

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import com.ekaai.callcanvas.design.ElementContent
import com.ekaai.callcanvas.design.ShapeKind
import com.ekaai.callcanvas.design.Stroke
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

@SuppressLint("ViewConstructor")
class ShapeElementView(context: Context) : View(context) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val path = Path()
    private val rect = RectF()
    private var shape = ElementContent.Shape()

    fun bind(shape: ElementContent.Shape) {
        if (this.shape == shape) return
        this.shape = shape
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val strokeWidth = shape.strokeWidth * min(w, h)
        val inset = strokeWidth / 2f
        rect.set(inset, inset, w - inset, h - inset)

        fill.shader = shape.fillColor2?.let {
            LinearGradient(0f, 0f, 0f, h, shape.fillColor, it, Shader.TileMode.CLAMP)
        }
        fill.color = shape.fillColor
        outline.color = shape.strokeColor
        outline.strokeWidth = strokeWidth

        buildPath(rect)
        if (shape.kind == ShapeKind.LINE) {
            outline.strokeWidth = maxOf(strokeWidth, h)
            outline.color = if (shape.strokeColor.isVisibleColor()) shape.strokeColor else shape.fillColor
            outline.strokeCap = Paint.Cap.ROUND
            canvas.drawLine(h / 2f, h / 2f, w - h / 2f, h / 2f, outline)
            return
        }
        canvas.drawPath(path, fill)
        if (strokeWidth > 0f && shape.strokeColor.isVisibleColor()) canvas.drawPath(path, outline)
    }

    private fun buildPath(r: RectF) {
        path.reset()
        when (shape.kind) {
            ShapeKind.RECT -> path.addRect(r, Path.Direction.CW)
            ShapeKind.ROUNDED_RECT -> {
                val radius = shape.cornerRadius * min(r.width(), r.height())
                path.addRoundRect(r, radius, radius, Path.Direction.CW)
            }

            ShapeKind.OVAL -> path.addOval(r, Path.Direction.CW)
            ShapeKind.TRIANGLE -> {
                path.moveTo(r.centerX(), r.top)
                path.lineTo(r.right, r.bottom)
                path.lineTo(r.left, r.bottom)
                path.close()
            }

            ShapeKind.STAR -> {
                val cx = r.centerX()
                val cy = r.centerY()
                for (i in 0 until STAR_POINTS * 2) {
                    val radiusScale = if (i % 2 == 0) 1f else STAR_INNER
                    val angle = Math.PI * i / STAR_POINTS - Math.PI / 2
                    val x = cx + (r.width() / 2f) * radiusScale * cos(angle).toFloat()
                    val y = cy + (r.height() / 2f) * radiusScale * sin(angle).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }

            ShapeKind.LINE -> Unit
        }
    }

    companion object {
        private const val STAR_POINTS = 5
        private const val STAR_INNER = 0.45f
    }
}

/**
 * Freehand strokes. Eraser strokes clear pixels of earlier strokes inside an offscreen layer, so every stroke stays
 * individually editable and undoable.
 */
@SuppressLint("ViewConstructor")
class DrawingElementView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val clear = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    private var strokes: List<Stroke> = emptyList()
    private var pending: Stroke? = null
    private var canvasWidth = 0
    private val path = Path()

    fun bind(drawing: ElementContent.Drawing) {
        if (strokes == drawing.strokes) return
        strokes = drawing.strokes
        invalidate()
    }

    /** Stroke being drawn in the editor, shown before it is committed to the document. */
    fun setPendingStroke(stroke: Stroke?) {
        pending = stroke
        invalidate()
    }

    fun setCanvasWidth(width: Int) {
        if (width == canvasWidth) return
        canvasWidth = width
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val all = pending?.let { strokes + it } ?: strokes
        if (all.isEmpty()) return
        val layer = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        all.forEach { stroke -> drawStroke(canvas, stroke) }
        canvas.restoreToCount(layer)
    }

    private fun drawStroke(canvas: Canvas, stroke: Stroke) {
        val pts = stroke.points
        if (pts.size < 2) return
        paint.xfermode = if (stroke.eraser) clear else null
        paint.color = stroke.color
        paint.strokeWidth = stroke.width * (if (canvasWidth > 0) canvasWidth else width)
        val w = width.toFloat()
        val h = height.toFloat()
        path.reset()
        path.moveTo(pts[0] * w, pts[1] * h)
        if (pts.size == 2) {
            // A tap draws a dot.
            path.lineTo(pts[0] * w + DOT_LENGTH, pts[1] * h)
        }
        var i = 2
        while (i + 1 < pts.size) {
            val px = pts[i - 2] * w
            val py = pts[i - 1] * h
            val x = pts[i] * w
            val y = pts[i + 1] * h
            path.quadTo(px, py, (px + x) / 2f, (py + y) / 2f)
            i += 2
        }
        path.lineTo(pts[pts.size - 2] * w, pts[pts.size - 1] * h)
        canvas.drawPath(path, paint)
    }

    companion object {
        private const val DOT_LENGTH = 0.1f
    }
}
