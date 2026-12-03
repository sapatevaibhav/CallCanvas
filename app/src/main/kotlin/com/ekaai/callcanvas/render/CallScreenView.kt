package com.ekaai.callcanvas.render

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import com.ekaai.callcanvas.design.Background
import com.ekaai.callcanvas.design.CallAction
import com.ekaai.callcanvas.design.CropRect
import com.ekaai.callcanvas.design.DesignDocument
import com.ekaai.callcanvas.design.DesignElement
import com.ekaai.callcanvas.design.Frame
import org.fossify.phone.R
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * Shared renderer for the editor canvas, previews, thumbnails and the live incoming call screen. Frames are
 * normalised, so the design stretches to whatever size this view has. Child order matches layer order.
 */
class CallScreenView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : ViewGroup(context, attrs) {
    var mode = RenderMode.EDITOR
        private set
    var actionHandler: CallActionHandler? = null
    var document: DesignDocument? = null
        private set

    private val backgroundImage = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val views = HashMap<String, View>()
    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var shaderKey: Any? = null
    private val minTouchPx = context.resources.getDimensionPixelSize(R.dimen.cc_min_touch_target)

    init {
        setWillNotDraw(false)
        clipChildren = true
        addView(backgroundImage)
    }

    fun render(document: DesignDocument, values: DynamicValues, assets: RenderAssets, mode: RenderMode) {
        this.document = document
        this.mode = mode
        val ctx = RenderContext(mode, values, assets) { action -> actionHandler?.onCallAction(action) }
        renderBackground(document.background, assets)

        val ordered = ArrayList<View>(document.elements.size)
        val alive = HashSet<String>()
        for (element in document.elements) {
            if (element.hidden) continue
            var view = views[element.id]
            if (view == null || !ElementRenderer.canReuse(view, element.content)) {
                view = ElementRenderer.create(context, element.content)
                views[element.id] = view
            }
            view.setTag(R.id.cc_element, element)
            ElementRenderer.bind(view, element, ctx)
            ordered += view
            alive += element.id
        }
        views.keys.retainAll(alive)

        // Re-attach in layer order without tearing down views that keep their state.
        val current = (1 until childCount).map { getChildAt(it) }
        if (current != ordered) {
            removeViewsInLayout(1, childCount - 1)
            ordered.forEach { addViewInLayout(it, -1, generateDefaultLayoutParams(), true) }
        }
        requestLayout()
        invalidate()
    }

    fun viewFor(elementId: String): View? = views[elementId]

    private fun renderBackground(background: Background, assets: RenderAssets) {
        if (background is Background.Image) {
            val asset = assets[background.assetId]
            backgroundImage.visibility = View.VISIBLE
            backgroundImage.foreground = ColorDrawable(background.overlayColor)
            val key = listOf(asset?.file, background.blur)
            if (backgroundImage.getTag(R.id.cc_load_key) != key) {
                backgroundImage.setTag(R.id.cc_load_key, key)
                AssetLoader.loadAsset(backgroundImage, asset, CropRect(), animate = mode.animated)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    backgroundImage.setRenderEffect(
                        if (background.blur) RenderEffect.createBlurEffect(
                            BLUR_RADIUS,
                            BLUR_RADIUS,
                            Shader.TileMode.CLAMP,
                        ) else null,
                    )
                }
            }
        } else if (backgroundImage.visibility != View.GONE) {
            backgroundImage.visibility = View.GONE
            backgroundImage.setTag(R.id.cc_load_key, null)
            AssetLoader.clear(backgroundImage)
        }
        shaderKey = null
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val bg = document?.background ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        when (bg) {
            is Background.Solid -> canvas.drawColor(bg.color)
            is Background.Image -> canvas.drawColor(bg.fallbackColor)
            is Background.Gradient -> {
                val key = Triple(bg, width, height)
                if (shaderKey != key) {
                    backgroundPaint.shader = gradientShader(bg, w, h)
                    shaderKey = key
                }
                canvas.drawRect(0f, 0f, w, h, backgroundPaint)
            }
        }
    }

    private fun gradientShader(bg: Background.Gradient, w: Float, h: Float): Shader {
        val colors = bg.colors.toIntArray()
        if (bg.radial) {
            return RadialGradient(
                w / 2f,
                h * RADIAL_CENTER_Y,
                max(hypot(w, h) * RADIAL_RADIUS, 1f),
                colors,
                null,
                Shader.TileMode.CLAMP,
            )
        }
        val angle = Math.toRadians(bg.angle.toDouble())
        val half = hypot(w, h) / 2f
        val dx = (cos(angle) * half).toFloat()
        val dy = (sin(angle) * half).toFloat()
        return LinearGradient(w / 2f - dx, h / 2f - dy, w / 2f + dx, h / 2f + dy, colors, null, Shader.TileMode.CLAMP)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        backgroundImage.measure(
            MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY),
        )
        for (i in 1 until childCount) {
            val child = getChildAt(i)
            val element = child.getTag(R.id.cc_element) as? DesignElement ?: continue
            val (cw, ch) = childSize(element, w, h)
            child.measure(
                MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY),
            )
        }
    }

    private fun childSize(element: DesignElement, w: Int, h: Int): Pair<Int, Int> {
        val vw = (element.frame.width * w).toInt().coerceAtLeast(1)
        val vh = (element.frame.height * h).toInt().coerceAtLeast(1)
        return if (element.isCallControl && mode.interactive) max(vw, minTouchPx) to max(vh, minTouchPx) else vw to vh
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        val h = b - t
        backgroundImage.layout(0, 0, w, h)
        for (i in 1 until childCount) {
            val child = getChildAt(i)
            val element = child.getTag(R.id.cc_element) as? DesignElement ?: continue
            layoutElement(child, element.frame, w, h)
        }
    }

    private fun layoutElement(child: View, frame: Frame, w: Int, h: Int) {
        val visualW = (frame.width * w).toInt().coerceAtLeast(1)
        val visualH = (frame.height * h).toInt().coerceAtLeast(1)
        val cx = frame.centerX * w
        val cy = frame.centerY * h
        val cw = child.measuredWidth
        val ch = child.measuredHeight
        val left = (cx - cw / 2f).toInt()
        val top = (cy - ch / 2f).toInt()
        child.layout(left, top, left + cw, top + ch)
        child.pivotX = cw / 2f
        child.pivotY = ch / 2f
        child.rotation = frame.rotation
        when (child) {
            is TextElementView -> child.setCanvasWidth(w)
            is DrawingElementView -> child.setCanvasWidth(w)
            is CallButtonView -> {
                child.visualWidth = visualW
                child.visualHeight = visualH
            }

            is SwipeControlView -> {
                child.visualWidth = visualW
                child.visualHeight = visualH
            }
        }
    }

    override fun shouldDelayChildPressedState() = false

    companion object {
        private const val BLUR_RADIUS = 40f
        private const val RADIAL_CENTER_Y = 0.3f
        private const val RADIAL_RADIUS = 0.6f

        /** Convenience for one-shot rendering. */
        fun actionHandler(block: (CallAction) -> Unit) = object : CallActionHandler {
            override fun onCallAction(action: CallAction) = block(action)
        }
    }
}
