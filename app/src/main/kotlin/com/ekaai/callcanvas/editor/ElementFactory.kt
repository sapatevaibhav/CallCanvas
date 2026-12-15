// Design data: colours and positions are the content itself.
@file:Suppress("MagicNumber")

package com.ekaai.callcanvas.editor

import com.ekaai.callcanvas.design.CallAction
import com.ekaai.callcanvas.design.DesignDocument
import com.ekaai.callcanvas.design.DesignElement
import com.ekaai.callcanvas.design.ElementContent
import com.ekaai.callcanvas.design.Frame
import com.ekaai.callcanvas.design.ShapeKind
import com.ekaai.callcanvas.design.SwipeOrientation
import com.ekaai.callcanvas.design.TextStyle

/** Default elements inserted from the editor toolbar, placed in the middle of the canvas. */
@Suppress("TooManyFunctions")
class ElementFactory(private val canvasAspect: Float) {

    /** Frame that is square on the current canvas. */
    private fun square(cx: Float, cy: Float, width: Float) = Frame.centered(cx, cy, width, width * canvasAspect)

    private fun element(frame: Frame, content: ElementContent) = DesignElement(EditorState.newId(), frame, content)

    fun text(text: String) = element(
        Frame.centered(0.5f, 0.5f, 0.7f, 0.06f),
        ElementContent.Text(text, TextStyle(size = 0.07f)),
    )

    fun callerName() = element(
        Frame.centered(0.5f, 0.42f, 0.84f, 0.07f),
        ElementContent.CallerName(TextStyle(size = 0.085f, weight = 600)),
    )

    fun phoneNumber() = element(
        Frame.centered(0.5f, 0.48f, 0.8f, 0.04f),
        ElementContent.PhoneNumber(TextStyle(size = 0.045f, color = 0xCCFFFFFF.toInt())),
    )

    fun photo() = element(square(0.5f, 0.28f, 0.36f), ElementContent.ContactPhoto())

    fun image(assetId: String, aspect: Float) = element(fit(aspect, 0.6f), ElementContent.Image(assetId))

    fun sticker(builtInId: String? = null, assetId: String? = null, aspect: Float = 1f) =
        element(fit(aspect, 0.28f), ElementContent.Sticker(builtInId = builtInId, assetId = assetId))

    fun shape(kind: ShapeKind) = when (kind) {
        ShapeKind.LINE -> element(
            Frame.centered(0.5f, 0.5f, 0.6f, 0.006f),
            ElementContent.Shape(kind, fillColor = 0xCCFFFFFF.toInt()),
        )
        else -> element(square(0.5f, 0.5f, 0.4f), ElementContent.Shape(kind, fillColor = 0x66FFFFFF))
    }

    /** Drawings cover the whole canvas so strokes can go anywhere. */
    fun drawing() = element(Frame(0f, 0f, 1f, 1f), ElementContent.Drawing())

    fun button(action: CallAction) = element(
        square(if (action == CallAction.ANSWER) 0.72f else 0.28f, 0.7f, 0.2f),
        ElementContent.CallButton(action),
    )

    fun swipe(orientation: SwipeOrientation) = when (orientation) {
        SwipeOrientation.HORIZONTAL -> element(
            Frame.centered(0.5f, 0.84f, 0.84f, 0.08f),
            ElementContent.SwipeControl(orientation),
        )
        SwipeOrientation.VERTICAL -> element(
            Frame.centered(0.5f, 0.75f, 0.24f, 0.3f),
            ElementContent.SwipeControl(orientation),
        )
        SwipeOrientation.RADIAL -> element(
            square(0.5f, 0.76f, 0.72f),
            ElementContent.SwipeControl(orientation, showHints = false),
        )
    }

    /** Fits an image of [aspect] (width / height) into [maxWidth] of the canvas. */
    private fun fit(aspect: Float, maxWidth: Float): Frame {
        val safeAspect = if (aspect.isFinite() && aspect > 0f) aspect else 1f
        var width = maxWidth
        var height = width * canvasAspect / safeAspect
        if (height > MAX_HEIGHT) {
            height = MAX_HEIGHT
            width = height * safeAspect / canvasAspect
        }
        return Frame.centered(0.5f, 0.5f, width, height)
    }

    companion object {
        private const val MAX_HEIGHT = 0.5f

        /** New designs start with the two mandatory call actions and the caller name. */
        fun blankDocument(id: String, name: String, canvasAspect: Float): DesignDocument {
            val factory = ElementFactory(canvasAspect)
            return DesignDocument(
                id = id,
                name = name,
                canvas = com.ekaai.callcanvas.design.CanvasConfig(
                    aspectWidth = canvasAspect * 100f,
                    aspectHeight = 100f,
                ),
                elements = listOf(
                    factory.callerName(),
                    factory.button(CallAction.REJECT).let { it.copy(frame = factory.square(0.25f, 0.85f, 0.2f)) },
                    factory.button(CallAction.ANSWER).let { it.copy(frame = factory.square(0.75f, 0.85f, 0.2f)) },
                ),
            )
        }
    }
}
