package com.ekaai.callcanvas.design

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed class ElementContent {
    open val isCallControl: Boolean get() = false
    open fun assetId(): String? = null

    @Serializable
    @SerialName("text")
    data class Text(val text: String, val style: TextStyle = TextStyle()) : ElementContent()

    @Serializable
    @SerialName("caller_name")
    data class CallerName(val style: TextStyle = TextStyle()) : ElementContent()

    @Serializable
    @SerialName("phone_number")
    data class PhoneNumber(
        val style: TextStyle = TextStyle(),
        /** Appends the number label, e.g. "Mobile". */
        val showLabel: Boolean = true,
    ) : ElementContent()

    @Serializable
    @SerialName("contact_photo")
    data class ContactPhoto(
        val shape: PhotoShape = PhotoShape.CIRCLE,
        val cornerRadius: Float = 0.15f,
        val borderColor: Int = 0x00000000,
        /** Fraction of the shorter side. */
        val borderWidth: Float = 0f,
        val placeholderColor: Int = 0xFF5E6AD2.toInt(),
    ) : ElementContent()

    @Serializable
    @SerialName("image")
    data class Image(
        val assetId: String,
        val crop: CropRect = CropRect(),
        val scaleMode: ScaleMode = ScaleMode.FIT,
        val flipHorizontal: Boolean = false,
        val flipVertical: Boolean = false,
        /** Fraction of the shorter side. */
        val cornerRadius: Float = 0f,
    ) : ElementContent() {
        override fun assetId() = assetId
    }

    /** Either a built-in sticker or an imported transparent image or GIF. */
    @Serializable
    @SerialName("sticker")
    data class Sticker(
        val builtInId: String? = null,
        val assetId: String? = null,
        val tint: Int? = null,
        val flipHorizontal: Boolean = false,
    ) : ElementContent() {
        override fun assetId() = assetId
    }

    @Serializable
    @SerialName("drawing")
    data class Drawing(val strokes: List<Stroke> = emptyList()) : ElementContent()

    @Serializable
    @SerialName("shape")
    data class Shape(
        val kind: ShapeKind = ShapeKind.ROUNDED_RECT,
        val fillColor: Int = 0x33FFFFFF,
        /** Optional second colour, makes the fill a vertical gradient. */
        val fillColor2: Int? = null,
        val strokeColor: Int = 0x00000000,
        /** Fraction of the shorter side. */
        val strokeWidth: Float = 0f,
        val cornerRadius: Float = 0.2f,
    ) : ElementContent()

    /** Tap control that answers or rejects the call. Cannot be deleted while it is the only one of its action. */
    @Serializable
    @SerialName("call_button")
    data class CallButton(
        val action: CallAction,
        val style: ButtonStyle = ButtonStyle.forAction(action),
    ) : ElementContent() {
        override val isCallControl get() = true
    }

    /** Draggable handle on a track or 360° pad. Swiping towards one end answers, towards the other end rejects. */
    @Serializable
    @SerialName("swipe")
    data class SwipeControl(
        val orientation: SwipeOrientation = SwipeOrientation.HORIZONTAL,
        /** If true, swiping to the end (right, up, or top/right) answers, otherwise it rejects. */
        val answerAtEnd: Boolean = true,
        val trackColor: Int = 0x33FFFFFF,
        val handleColor: Int = 0xFFFFFFFF.toInt(),
        val handleIconColor: Int = 0xFF1B1B1B.toInt(),
        val answerColor: Int = 0xFF2EBD59.toInt(),
        val rejectColor: Int = 0xFFE5484D.toInt(),
        val showHints: Boolean = true,
        val hintColor: Int = 0xCCFFFFFF.toInt(),
        val answerIcon: String = IconIds.CALL,
        val rejectIcon: String = IconIds.CALL_END,
        /** Fraction of the track length the handle must travel to trigger an action. */
        val threshold: Float = 0.75f,
        /** Optional outer ring around the handle (transparent = none). */
        val handleRingColor: Int = 0x00000000,
        /** Optional answer/reject accent arcs at the ends of a horizontal pill track. */
        val endArcs: Boolean = false,
    ) : ElementContent() {
        override val isCallControl get() = true
    }
}

enum class CallAction { ANSWER, REJECT }

enum class SwipeOrientation { HORIZONTAL, VERTICAL, RADIAL }

enum class PhotoShape { CIRCLE, ROUNDED, SQUARE }

enum class ScaleMode { FIT, FILL }

enum class ShapeKind { RECT, ROUNDED_RECT, OVAL, TRIANGLE, STAR, LINE }

enum class ButtonShape { CIRCLE, ROUNDED, PILL }

enum class TextAlign { START, CENTER, END }

enum class FontFamilyId { GOEIST, SANS, SERIF, MONOSPACE, CONDENSED, CURSIVE }

@Serializable
data class TextStyle(
    val font: FontFamilyId = FontFamilyId.GOEIST,
    /** Fraction of the canvas width. Text shrinks to fit its frame when needed. */
    val size: Float = 0.06f,
    val weight: Int = 400,
    val italic: Boolean = false,
    val color: Int = 0xFFFFFFFF.toInt(),
    val align: TextAlign = TextAlign.CENTER,
    /** In ems. */
    val letterSpacing: Float = 0f,
    val lineHeight: Float = 1.15f,
    val shadowColor: Int = 0x00000000,
    /** Fraction of the font size. */
    val shadowRadius: Float = 0f,
    val shadowDx: Float = 0f,
    val shadowDy: Float = 0f,
    val strokeColor: Int = 0x00000000,
    /** Fraction of the font size. */
    val strokeWidth: Float = 0f,
    val allCaps: Boolean = false,
)

@Serializable
data class ButtonStyle(
    val shape: ButtonShape = ButtonShape.CIRCLE,
    val backgroundColor: Int,
    val iconColor: Int = 0xFFFFFFFF.toInt(),
    val icon: String,
    val label: String = "",
    val labelColor: Int = 0xFFFFFFFF.toInt(),
    val borderColor: Int = 0x00000000,
    val pulse: Boolean = false,
) {
    companion object {
        fun forAction(action: CallAction) = when (action) {
            CallAction.ANSWER -> ButtonStyle(backgroundColor = 0xFF2EBD59.toInt(), icon = IconIds.CALL)
            CallAction.REJECT -> ButtonStyle(backgroundColor = 0xFFE5484D.toInt(), icon = IconIds.CALL_END)
        }
    }
}

/** Normalised crop of the source image. */
@Serializable
data class CropRect(val left: Float = 0f, val top: Float = 0f, val right: Float = 1f, val bottom: Float = 1f) {
    val isFull get() = left <= 0f && top <= 0f && right >= 1f && bottom >= 1f
}

/**
 * Freehand stroke. Points are interleaved x,y pairs normalised to the drawing element frame. Width is a fraction of
 * the canvas width. Eraser strokes clear earlier strokes of the same drawing.
 */
@Serializable
data class Stroke(
    val points: List<Float>,
    val color: Int = 0xFFFFFFFF.toInt(),
    val width: Float = 0.012f,
    val eraser: Boolean = false,
)

object IconIds {
    const val CALL = "call"
    const val CALL_END = "call_end"
    const val MESSAGE = "message"
    const val CHECK = "check"
    const val CLOSE = "close"
    const val HEART = "heart"
    const val ARROW = "arrow"

    val all = listOf(CALL, CALL_END, MESSAGE, CHECK, CLOSE, HEART, ARROW)
}
