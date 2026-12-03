package com.ekaai.callcanvas.design

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * A call screen design. Positions and sizes are normalised to the canvas (0..1), so the same document renders on
 * any screen size. Elements are drawn in list order, the last element is on top.
 */
@Serializable
data class DesignDocument(
    val id: String,
    val name: String,
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val canvas: CanvasConfig = CanvasConfig(),
    val background: Background = Background.Solid(),
    val elements: List<DesignElement> = emptyList(),
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    /** Preset this design was copied from, if any. */
    val sourcePresetId: String? = null,
) {
    fun element(id: String) = elements.firstOrNull { it.id == id }

    fun assetIds(): Set<String> = buildSet {
        (background as? Background.Image)?.assetId?.let(::add)
        elements.forEach { element -> element.content.assetId()?.let(::add) }
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

/** Reference aspect ratio used by the editor. Rendering stretches positions to the real screen. */
@Serializable
data class CanvasConfig(
    val aspectWidth: Float = 9f,
    val aspectHeight: Float = 19.5f,
) {
    val aspectRatio get() = aspectWidth / aspectHeight
}

@Serializable
sealed class Background {
    @Serializable
    @SerialName("solid")
    data class Solid(val color: Int = 0xFF101418.toInt()) : Background()

    @Serializable
    @SerialName("gradient")
    data class Gradient(
        val colors: List<Int> = listOf(0xFF1D2671.toInt(), 0xFFC33764.toInt()),
        /** Degrees, 0 is left to right, 90 is top to bottom. */
        val angle: Float = 90f,
        val radial: Boolean = false,
    ) : Background()

    @Serializable
    @SerialName("image")
    data class Image(
        val assetId: String,
        val fallbackColor: Int = 0xFF101418.toInt(),
        /** Colour drawn over the image to keep text readable. */
        val overlayColor: Int = 0x00000000,
        val blur: Boolean = false,
    ) : Background()
}

/** Top-left based frame in normalised canvas units. Rotation is in degrees around the frame centre. */
@Serializable
data class Frame(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val rotation: Float = 0f,
) {
    val centerX get() = x + width / 2f
    val centerY get() = y + height / 2f
    val right get() = x + width
    val bottom get() = y + height

    fun offset(dx: Float, dy: Float) = copy(x = x + dx, y = y + dy)

    companion object {
        fun centered(cx: Float, cy: Float, width: Float, height: Float, rotation: Float = 0f) =
            Frame(cx - width / 2f, cy - height / 2f, width, height, rotation)
    }
}

@Serializable
data class DesignElement(
    val id: String,
    val frame: Frame,
    val content: ElementContent,
    val opacity: Float = 1f,
    val locked: Boolean = false,
    val hidden: Boolean = false,
    val name: String? = null,
) {
    val isCallControl get() = content.isCallControl
}
