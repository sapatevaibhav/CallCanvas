package com.ekaai.callcanvas.editor

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.FrameLayout
import com.ekaai.callcanvas.design.CanvasConfig
import com.ekaai.callcanvas.design.DesignDocument
import com.ekaai.callcanvas.design.DesignValidator
import com.ekaai.callcanvas.design.ElementContent
import com.ekaai.callcanvas.design.Frame
import com.ekaai.callcanvas.design.Stroke
import com.ekaai.callcanvas.render.CallScreenView
import com.ekaai.callcanvas.render.DrawingElementView
import com.ekaai.callcanvas.render.DynamicValues
import com.ekaai.callcanvas.render.RenderAssets
import com.ekaai.callcanvas.render.RenderMode
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Editor canvas. Hosts a [CallScreenView] in editor mode and draws selection, handles, guides and safe areas on top.
 * Touch positions are converted to unzoomed canvas pixels before any geometry is applied.
 */
@Suppress("TooManyFunctions")
class EditorCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    interface Listener {
        fun onSelect(id: String?)
        fun onTransformStart()
        fun onTransform(id: String, frame: Frame)
        fun onTransformEnd()
        fun onStroke(drawingId: String, stroke: Stroke)
        fun onDoubleTapElement(id: String)

        /** Finger lifted, whatever the gesture was. */
        fun onTouchFinished()
    }

    private enum class Gesture { NONE, MOVE, RESIZE, ROTATE, DRAW, PAN }

    val screen = CallScreenView(context)
    var listener: Listener? = null
    private var document: DesignDocument? = null
    private var selectedId: String? = null

    /** Preview aspect (width / height). Does not change the document. */
    var previewAspect = CanvasConfig().aspectRatio
        set(value) { field = value; requestLayout() }
    var safeTopFraction = DEFAULT_SAFE_TOP
    var safeBottomFraction = DEFAULT_SAFE_BOTTOM
    var showSafeArea = true
        set(value) { field = value; invalidate() }

    /** When set, single-finger touches draw into this drawing element. */
    var drawingTargetId: String? = null
    var brushColor = Color.WHITE
    var brushWidth = Stroke(emptyList()).width
    var eraser = false

    private var baseLeft = 0f
    private var baseTop = 0f
    private var baseW = 1f
    private var baseH = 1f
    private var zoom = 1f
    private var panX = 0f
    private var panY = 0f

    private var gesture = Gesture.NONE
    private var activeHandle: Handle? = null
    private var startFrame: Frame? = null
    // Normalised so a canvas resize during a gesture (panel opening) does not make the element jump.
    private var downX = 0f
    private var downY = 0f
    private var lastPanX = 0f
    private var lastPanY = 0f
    private var guidesV = emptyList<Float>()
    private var guidesH = emptyList<Float>()
    private val strokePoints = ArrayList<Float>()

    private val density = resources.displayMetrics.density
    private val handleRadius = HANDLE_RADIUS_DP * density
    private val handleTouch = HANDLE_TOUCH_DP * density
    private val rotateDistance = ROTATE_DISTANCE_DP * density
    private val minElementPx = MIN_ELEMENT_DP * density
    private val snapper = Snapper(thresholdPx = SNAP_DP * density)

    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = OUTLINE_DP * density
        color = SELECTION_COLOR
    }
    private val lockedPaint = Paint(outlinePaint).apply {
        pathEffect = DashPathEffect(floatArrayOf(DASH_ON_DP * density, DASH_OFF_DP * density), 0f)
    }
    private val handleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = GUIDE_COLOR
        strokeWidth = density
    }
    private val safePaint = Paint().apply { color = SAFE_FILL_COLOR }
    private val safeLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = SAFE_LINE_COLOR
        strokeWidth = density
        pathEffect = DashPathEffect(floatArrayOf(DASH_OFF_DP * density, DASH_OFF_DP * density), 0f)
    }
    private val path = Path()

    private val scaleListener = object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val newZoom = (zoom * detector.scaleFactor).coerceIn(MIN_ZOOM, MAX_ZOOM)
            val factor = newZoom / zoom
            // Keep the focal point fixed.
            panX = detector.focusX - baseLeft - (detector.focusX - baseLeft - panX) * factor
            panY = detector.focusY - baseTop - (detector.focusY - baseTop - panY) * factor
            zoom = newZoom
            applyTransform()
            return true
        }
    }
    private val scaleDetector = ScaleGestureDetector(context, scaleListener)

    private val tapDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (drawingTargetId != null) return false
            val (x, y) = toCanvas(e.x, e.y)
            val hit = hitTest(x, y)
            if (hit != null) listener?.onDoubleTapElement(hit) else resetZoom()
            return true
        }
    })

    init {
        setWillNotDraw(false)
        clipChildren = true
        addView(screen)
    }

    fun update(document: DesignDocument, selectedId: String?, values: DynamicValues, assets: RenderAssets) {
        this.document = document
        this.selectedId = selectedId
        screen.render(document, values, assets, RenderMode.EDITOR)
        invalidate()
    }

    fun resetZoom() {
        zoom = 1f
        panX = 0f
        panY = 0f
        applyTransform()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val pad = CANVAS_PADDING_DP * density
        val availW = (w - 2 * pad).coerceAtLeast(1f)
        val availH = (h - 2 * pad).coerceAtLeast(1f)
        if (availW / availH > previewAspect) {
            baseH = availH
            baseW = availH * previewAspect
        } else {
            baseW = availW
            baseH = availW / previewAspect
        }
        baseLeft = (w - baseW) / 2f
        baseTop = (h - baseH) / 2f
        screen.measure(
            MeasureSpec.makeMeasureSpec(baseW.toInt(), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(baseH.toInt(), MeasureSpec.EXACTLY),
        )
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        screen.layout(baseLeft.toInt(), baseTop.toInt(), (baseLeft + baseW).toInt(), (baseTop + baseH).toInt())
        applyTransform()
    }

    private fun applyTransform() {
        screen.pivotX = 0f
        screen.pivotY = 0f
        screen.scaleX = zoom
        screen.scaleY = zoom
        screen.translationX = panX
        screen.translationY = panY
        invalidate()
    }

    private fun toCanvas(sx: Float, sy: Float) = Pair((sx - baseLeft - panX) / zoom, (sy - baseTop - panY) / zoom)
    private fun toScreenX(cx: Float) = baseLeft + panX + cx * zoom
    private fun toScreenY(cy: Float) = baseTop + panY + cy * zoom

    private fun hitTest(x: Float, y: Float): String? {
        val doc = document ?: return null
        val slop = HIT_SLOP_DP * density / zoom
        return doc.elements.lastOrNull { !it.hidden && Geometry.hitTest(it.frame, x, y, baseW, baseH, slop) }?.id
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        tapDetector.onTouchEvent(event)
        if (event.pointerCount > 1 || scaleDetector.isInProgress) {
            if (gesture == Gesture.DRAW) strokePoints.clear()
            if (gesture != Gesture.PAN) finishGesture(commit = gesture != Gesture.DRAW)
            gesture = Gesture.PAN
            scaleDetector.onTouchEvent(event)
            handleTwoFingerPan(event)
            return true
        }
        scaleDetector.onTouchEvent(event)
        val (x, y) = toCanvas(event.x, event.y)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> onDown(event, x, y)
            MotionEvent.ACTION_MOVE -> onMove(event, x, y)
            MotionEvent.ACTION_UP -> finishGesture(commit = true)
            MotionEvent.ACTION_CANCEL -> finishGesture(commit = false)
        }
        return true
    }

    private fun onDown(event: MotionEvent, x: Float, y: Float) {
        downX = x / baseW
        downY = y / baseH
        lastPanX = event.x
        lastPanY = event.y
        parent?.requestDisallowInterceptTouchEvent(true)

        val drawingId = drawingTargetId
        if (drawingId != null) {
            gesture = Gesture.DRAW
            strokePoints.clear()
            addStrokePoint(drawingId, x, y)
            return
        }

        if (startHandleGesture(x, y)) return
        val doc = document ?: return
        val hit = hitTest(x, y)
        if (hit != selectedId) {
            selectedId = hit
            listener?.onSelect(hit)
        }
        val element = hit?.let { doc.element(it) }
        when {
            element != null && !element.locked -> startGesture(Gesture.MOVE, element.frame)
            element == null && zoom > 1f -> gesture = Gesture.PAN
            else -> gesture = Gesture.NONE
        }
        invalidate()
    }

    /** Starts a rotate or resize gesture when the touch lands on a handle of the selected element. */
    private fun startHandleGesture(x: Float, y: Float): Boolean {
        val selected = selectedId?.let { document?.element(it) } ?: return false
        if (selected.locked) return false
        val handleSlop = handleTouch / zoom
        val rotate = Geometry.rotationHandlePosition(selected.frame, baseW, baseH, rotateDistance / zoom)
        if (hypot(rotate.x - x, rotate.y - y) <= handleSlop) {
            startGesture(Gesture.ROTATE, selected.frame)
            return true
        }
        val handle = visibleHandles(selected.frame).firstOrNull { h ->
            val p = Geometry.handlePosition(selected.frame, h, baseW, baseH)
            hypot(p.x - x, p.y - y) <= handleSlop
        } ?: return false
        activeHandle = handle
        startGesture(Gesture.RESIZE, selected.frame)
        return true
    }

    private fun startGesture(type: Gesture, frame: Frame) {
        gesture = type
        startFrame = frame
        listener?.onTransformStart()
    }

    private fun onMove(event: MotionEvent, x: Float, y: Float) {
        val id = selectedId
        val start = startFrame
        when (gesture) {
            Gesture.MOVE, Gesture.RESIZE, Gesture.ROTATE -> if (id != null && start != null) {
                transformTo(id, start, x, y)?.let { listener?.onTransform(id, it) }
            }

            Gesture.DRAW -> drawingTargetId?.let { addStrokePoint(it, x, y) }
            Gesture.PAN -> {
                panX += event.x - lastPanX
                panY += event.y - lastPanY
                lastPanX = event.x
                lastPanY = event.y
                clampPan()
                applyTransform()
            }

            Gesture.NONE -> Unit
        }
    }

    /** Frame for the current move, resize or rotate gesture with the pointer at [x], [y]. */
    private fun transformTo(id: String, start: Frame, x: Float, y: Float): Frame? = when (gesture) {
        Gesture.MOVE -> {
            val moved = keepOnCanvas(start.offset(x / baseW - downX, y / baseH - downY))
            val others = document?.elements?.filter { it.id != id && !it.hidden }?.map { it.frame }.orEmpty()
            val snap = snapper.snapMove(moved, others, baseW, baseH)
            guidesV = snap.verticalGuides
            guidesH = snap.horizontalGuides
            snap.frame
        }

        Gesture.RESIZE -> activeHandle?.let { handle ->
            val dx = x - downX * baseW
            val dy = y - downY * baseH
            val content = document?.element(id)?.content
            // Call controls keep a usable minimum size; decorations only a small floor.
            val minSize = content?.let { DesignValidator.minControlSize(it) }
            val minW = minSize?.let { maxOf(it.first * baseW, minElementPx) } ?: minElementPx
            val minH = minSize?.let { maxOf(it.second * baseH, minElementPx) } ?: minElementPx
            Geometry.resize(start, handle, dx, dy, baseW, baseH, keepsAspect(id), minElementPx, minW, minH)
        }

        Gesture.ROTATE -> start.copy(rotation = Geometry.snapRotation(Geometry.rotationAt(start, x, y, baseW, baseH)))
        else -> null
    }

    private fun handleTwoFingerPan(event: MotionEvent) {
        val fx = (0 until event.pointerCount).map { event.getX(it) }.average().toFloat()
        val fy = (0 until event.pointerCount).map { event.getY(it) }.average().toFloat()
        when (event.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> Unit
            MotionEvent.ACTION_MOVE -> if (!scaleDetector.isInProgress) {
                panX += fx - lastPanX
                panY += fy - lastPanY
                clampPan()
                applyTransform()
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> gesture = Gesture.NONE
        }
        lastPanX = fx
        lastPanY = fy
    }

    private fun clampPan() {
        val limitX = baseW * zoom * PAN_LIMIT
        val limitY = baseH * zoom * PAN_LIMIT
        panX = panX.coerceIn(-limitX, limitX)
        panY = panY.coerceIn(-limitY, limitY)
    }

    private fun finishGesture(commit: Boolean) {
        when (gesture) {
            Gesture.MOVE, Gesture.RESIZE, Gesture.ROTATE -> listener?.onTransformEnd()
            Gesture.DRAW -> {
                val id = drawingTargetId
                pendingView()?.setPendingStroke(null)
                if (commit && id != null && strokePoints.size >= 2) {
                    listener?.onStroke(
                        id,
                        Stroke(points = strokePoints.toList(), color = brushColor, width = brushWidth, eraser = eraser),
                    )
                }
                strokePoints.clear()
            }

            else -> Unit
        }
        gesture = Gesture.NONE
        activeHandle = null
        startFrame = null
        listener?.onTouchFinished()
        guidesV = emptyList()
        guidesH = emptyList()
        invalidate()
    }

    /** At least part of the element stays on the canvas, and its centre stays inside it. */
    private fun keepOnCanvas(frame: Frame): Frame {
        val cx = frame.centerX.coerceIn(0f, 1f)
        val cy = frame.centerY.coerceIn(0f, 1f)
        return Frame.centered(cx, cy, frame.width, frame.height, frame.rotation)
    }

    private fun pendingView() = drawingTargetId?.let { screen.viewFor(it) as? DrawingElementView }

    private fun addStrokePoint(drawingId: String, x: Float, y: Float) {
        val frame = document?.element(drawingId)?.frame ?: return
        val local = Geometry.toLocal(frame, x, y, baseW, baseH)
        // Local coordinates are centred on the frame; strokes are stored from its top-left corner.
        val nx = local.x / (frame.width * baseW) + HALF
        val ny = local.y / (frame.height * baseH) + HALF
        val n = strokePoints.size
        // Skip points closer than a pixel to keep stored strokes small.
        if (n >= 2) {
            val dx = (strokePoints[n - 2] - nx) * frame.width * baseW
            val dy = (strokePoints[n - 1] - ny) * frame.height * baseH
            if (hypot(dx, dy) < density) return
        }
        strokePoints.add(nx)
        strokePoints.add(ny)
        pendingView()?.setPendingStroke(Stroke(strokePoints.toList(), brushColor, brushWidth, eraser))
    }

    private fun keepsAspect(id: String) = when (document?.element(id)?.content) {
        is ElementContent.Image, is ElementContent.Sticker, is ElementContent.ContactPhoto -> true
        else -> false
    }

    /** Edge handles only when the element is big enough on screen to fit them. */
    private fun visibleHandles(frame: Frame): List<Handle> {
        val wPx = frame.width * baseW * zoom
        val hPx = frame.height * baseH * zoom
        val corners = listOf(Handle.TOP_LEFT, Handle.TOP_RIGHT, Handle.BOTTOM_RIGHT, Handle.BOTTOM_LEFT)
        val edges = buildList {
            if (wPx > handleTouch * EDGE_HANDLE_SPACE) {
                add(Handle.TOP)
                add(Handle.BOTTOM)
            }
            if (hPx > handleTouch * EDGE_HANDLE_SPACE) {
                add(Handle.LEFT)
                add(Handle.RIGHT)
            }
        }
        return corners + edges
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (showSafeArea) drawSafeArea(canvas)
        drawGuides(canvas)
        val element = selectedId?.let { document?.element(it) } ?: return
        if (element.hidden || drawingTargetId != null) return
        drawSelection(canvas, element.frame, element.locked)
    }

    private fun drawSafeArea(canvas: Canvas) {
        val left = toScreenX(0f)
        val right = toScreenX(baseW)
        val topBand = toScreenY(baseH * safeTopFraction)
        val bottomBand = toScreenY(baseH * (1f - safeBottomFraction))
        canvas.drawRect(left, toScreenY(0f), right, topBand, safePaint)
        canvas.drawRect(left, bottomBand, right, toScreenY(baseH), safePaint)
        canvas.drawLine(left, topBand, right, topBand, safeLine)
        canvas.drawLine(left, bottomBand, right, bottomBand, safeLine)
    }

    private fun drawGuides(canvas: Canvas) {
        guidesV.forEach { gx ->
            val x = toScreenX(gx * baseW)
            canvas.drawLine(x, toScreenY(0f), x, toScreenY(baseH), guidePaint)
        }
        guidesH.forEach { gy ->
            val y = toScreenY(gy * baseH)
            canvas.drawLine(toScreenX(0f), y, toScreenX(baseW), y, guidePaint)
        }
    }

    private fun drawSelection(canvas: Canvas, frame: Frame, locked: Boolean) {
        val corners = listOf(Handle.TOP_LEFT, Handle.TOP_RIGHT, Handle.BOTTOM_RIGHT, Handle.BOTTOM_LEFT)
            .map { Geometry.handlePosition(frame, it, baseW, baseH) }
        path.reset()
        corners.forEachIndexed { i, p ->
            if (i == 0) path.moveTo(toScreenX(p.x), toScreenY(p.y)) else path.lineTo(toScreenX(p.x), toScreenY(p.y))
        }
        path.close()
        canvas.drawPath(path, if (locked) lockedPaint else outlinePaint)
        if (locked) return

        val top = Geometry.handlePosition(frame, Handle.TOP, baseW, baseH)
        val rotate = Geometry.rotationHandlePosition(frame, baseW, baseH, rotateDistance / zoom)
        canvas.drawLine(toScreenX(top.x), toScreenY(top.y), toScreenX(rotate.x), toScreenY(rotate.y), outlinePaint)
        drawHandle(canvas, toScreenX(rotate.x), toScreenY(rotate.y), handleRadius * ROTATE_HANDLE_SCALE)
        visibleHandles(frame).forEach { h ->
            val p = Geometry.handlePosition(frame, h, baseW, baseH)
            val radius = if (h.isCorner) handleRadius else handleRadius * EDGE_HANDLE_SCALE
            drawHandle(canvas, toScreenX(p.x), toScreenY(p.y), radius)
        }
    }

    private fun drawHandle(canvas: Canvas, x: Float, y: Float, r: Float) {
        canvas.drawCircle(x, y, r, handleFill)
        canvas.drawCircle(x, y, r, outlinePaint)
    }

    /** Smallest canvas side in pixels, used by the activity to place new elements sensibly. */
    val canvasMinSide get() = min(baseW, baseH)
    val canvasSize get() = Pair(baseW, max(baseH, 1f))

    companion object {
        private const val MIN_ZOOM = 1f
        private const val HALF = 0.5f
        private const val DEFAULT_SAFE_TOP = 0.04f
        private const val DEFAULT_SAFE_BOTTOM = 0.03f
        private const val HANDLE_RADIUS_DP = 9f
        private const val HANDLE_TOUCH_DP = 26f
        private const val ROTATE_DISTANCE_DP = 34f
        private const val MIN_ELEMENT_DP = 16f
        private const val SNAP_DP = 6f
        private const val OUTLINE_DP = 1.5f
        private const val DASH_ON_DP = 6f
        private const val DASH_OFF_DP = 4f
        private const val CANVAS_PADDING_DP = 12f
        private const val HIT_SLOP_DP = 4f
        private const val PAN_LIMIT = 0.75f
        private const val EDGE_HANDLE_SPACE = 3
        private const val ROTATE_HANDLE_SCALE = 1.15f
        private const val EDGE_HANDLE_SCALE = 0.75f
        private const val SAFE_FILL_COLOR = 0x33FF9800
        private const val SAFE_LINE_COLOR = 0x99FF9800.toInt()
        private const val MAX_ZOOM = 5f
        private const val SELECTION_COLOR = 0xFF2196F3.toInt()
        private const val GUIDE_COLOR = 0xFFFF4081.toInt()
    }
}
