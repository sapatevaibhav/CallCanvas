package com.ekaai.callcanvas.editor

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.ekaai.callcanvas.design.CropRect
import kotlin.math.abs
import kotlin.math.min

/** Shows a bitmap with a draggable crop rectangle. Drag corners to resize, drag inside to move. */
@SuppressLint("ViewConstructor")
class CropView(context: Context, private val bitmap: Bitmap, initial: CropRect) : View(context) {
    var crop = initial
        private set

    private val imageRect = RectF()
    private val cropRect = RectF()
    private val dim = Paint().apply { color = 0x99000000.toInt() }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2f * resources.displayMetrics.density
    }
    private val handle = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
    private val touch = TOUCH_DP * resources.displayMetrics.density
    private var dragCorner = -1
    private var moving = false
    private var lastX = 0f
    private var lastY = 0f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val scale = min(w.toFloat() / bitmap.width, h.toFloat() / bitmap.height)
        val bw = bitmap.width * scale
        val bh = bitmap.height * scale
        imageRect.set((w - bw) / 2f, (h - bh) / 2f, (w + bw) / 2f, (h + bh) / 2f)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawBitmap(bitmap, null, imageRect, null)
        cropRect.set(
            imageRect.left + crop.left * imageRect.width(),
            imageRect.top + crop.top * imageRect.height(),
            imageRect.left + crop.right * imageRect.width(),
            imageRect.top + crop.bottom * imageRect.height(),
        )
        canvas.drawRect(imageRect.left, imageRect.top, imageRect.right, cropRect.top, dim)
        canvas.drawRect(imageRect.left, cropRect.bottom, imageRect.right, imageRect.bottom, dim)
        canvas.drawRect(imageRect.left, cropRect.top, cropRect.left, cropRect.bottom, dim)
        canvas.drawRect(cropRect.right, cropRect.top, imageRect.right, cropRect.bottom, dim)
        canvas.drawRect(cropRect, line)
        corners().forEach { (x, y) -> canvas.drawCircle(x, y, touch / HANDLE_FRACTION, handle) }
    }

    private fun corners() = listOf(
        cropRect.left to cropRect.top, cropRect.right to cropRect.top,
        cropRect.right to cropRect.bottom, cropRect.left to cropRect.bottom,
    )

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val nx = (event.x - imageRect.left) / imageRect.width()
        val ny = (event.y - imageRect.top) / imageRect.height()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragCorner = corners().indexOfFirst { (x, y) -> abs(x - event.x) < touch && abs(y - event.y) < touch }
                moving = dragCorner < 0 && cropRect.contains(event.x, event.y)
                lastX = nx
                lastY = ny
                parent?.requestDisallowInterceptTouchEvent(true)
            }

            MotionEvent.ACTION_MOVE -> {
                val c = crop
                crop = when {
                    dragCorner == TOP_LEFT -> c.copy(
                        left = nx.coerceIn(0f, c.right - MIN),
                        top = ny.coerceIn(0f, c.bottom - MIN),
                    )
                    dragCorner == TOP_RIGHT -> c.copy(
                        right = nx.coerceIn(c.left + MIN, 1f),
                        top = ny.coerceIn(0f, c.bottom - MIN),
                    )
                    dragCorner == BOTTOM_RIGHT -> c.copy(
                        right = nx.coerceIn(c.left + MIN, 1f),
                        bottom = ny.coerceIn(c.top + MIN, 1f),
                    )
                    dragCorner == BOTTOM_LEFT -> c.copy(
                        left = nx.coerceIn(0f, c.right - MIN),
                        bottom = ny.coerceIn(c.top + MIN, 1f),
                    )
                    moving -> {
                        val dx = (nx - lastX).coerceIn(-c.left, 1f - c.right)
                        val dy = (ny - lastY).coerceIn(-c.top, 1f - c.bottom)
                        CropRect(c.left + dx, c.top + dy, c.right + dx, c.bottom + dy)
                    }
                    else -> c
                }
                lastX = nx
                lastY = ny
                invalidate()
            }
        }
        return true
    }

    fun reset() {
        crop = CropRect()
        invalidate()
    }

    companion object {
        private const val MIN = 0.06f
        private const val TOUCH_DP = 28f
        private const val HANDLE_FRACTION = 3f
        private const val TOP_LEFT = 0
        private const val TOP_RIGHT = 1
        private const val BOTTOM_RIGHT = 2
        private const val BOTTOM_LEFT = 3
    }
}
