package com.ekaai.callcanvas.render

import android.content.Context
import android.view.View
import android.widget.ImageView
import androidx.core.content.ContextCompat
import com.ekaai.callcanvas.design.DesignElement
import com.ekaai.callcanvas.design.ElementContent
import com.ekaai.callcanvas.design.PhotoShape
import com.ekaai.callcanvas.design.ScaleMode
import org.fossify.phone.R

/** State shared by all elements of one render pass. */
class RenderContext(
    val mode: RenderMode,
    val values: DynamicValues,
    val assets: RenderAssets,
    val onAction: (com.ekaai.callcanvas.design.CallAction) -> Unit,
) {
    private var animatedCount = 0

    /** Caps simultaneous GIF animations so memory stays bounded. */
    fun allowAnimation(): Boolean {
        if (!mode.animated || animatedCount >= MAX_ANIMATED) return false
        animatedCount++
        return true
    }

    companion object {
        const val MAX_ANIMATED = 4
    }
}

/** Creates and updates the view for each element type. Decorative views never take touches. */
object ElementRenderer {

    fun create(context: Context, content: ElementContent): View = when (content) {
        is ElementContent.Text, is ElementContent.CallerName, is ElementContent.PhoneNumber -> TextElementView(context)
        is ElementContent.ContactPhoto, is ElementContent.Image, is ElementContent.Sticker -> ClippedImageView(context)
        is ElementContent.Shape -> ShapeElementView(context)
        is ElementContent.Drawing -> DrawingElementView(context)
        is ElementContent.CallButton -> CallButtonView(context)
        is ElementContent.SwipeControl -> SwipeControlView(context)
    }

    fun canReuse(view: View, content: ElementContent): Boolean = when (content) {
        is ElementContent.Text, is ElementContent.CallerName, is ElementContent.PhoneNumber -> view is TextElementView
        is ElementContent.ContactPhoto, is ElementContent.Image, is ElementContent.Sticker -> view is ClippedImageView
        is ElementContent.Shape -> view is ShapeElementView
        is ElementContent.Drawing -> view is DrawingElementView
        is ElementContent.CallButton -> view is CallButtonView
        is ElementContent.SwipeControl -> view is SwipeControlView
    }

    fun bind(view: View, element: DesignElement, ctx: RenderContext) {
        bindCommon(view, element, ctx)
        when (val c = element.content) {
            is ElementContent.Text -> (view as TextElementView).bind(c.text, c.style)
            is ElementContent.CallerName -> (view as TextElementView).bind(ctx.values.callerName, c.style)
            is ElementContent.PhoneNumber -> (view as TextElementView).bind(phoneText(c, ctx.values), c.style)
            is ElementContent.ContactPhoto -> bindPhoto(view as ClippedImageView, c, ctx)
            is ElementContent.Image -> bindImage(view as ClippedImageView, c, ctx)
            is ElementContent.Sticker -> bindSticker(view as ClippedImageView, c, ctx)
            is ElementContent.Shape -> (view as ShapeElementView).bind(c)
            is ElementContent.Drawing -> (view as DrawingElementView).bind(c)
            is ElementContent.CallButton, is ElementContent.SwipeControl -> bindControl(view, c, ctx)
        }
    }

    private fun bindControl(view: View, content: ElementContent, ctx: RenderContext) {
        val onAction = if (ctx.mode.interactive) ctx.onAction else null
        when (content) {
            is ElementContent.CallButton -> (view as CallButtonView).apply {
                bind(content, ctx.mode.interactive, ctx.mode.animated)
                this.onAction = onAction
            }

            is ElementContent.SwipeControl -> (view as SwipeControlView).apply {
                bind(content, ctx.mode.interactive, ctx.mode.animated)
                this.onAction = onAction
            }

            else -> Unit
        }
    }

    private fun bindCommon(view: View, element: DesignElement, ctx: RenderContext) {
        view.alpha = element.opacity
        val decorative = !element.isCallControl || !ctx.mode.interactive
        if (decorative) {
            view.isClickable = false
            view.isFocusable = false
        }
        // Only text and controls are announced; decorations are hidden from screen readers.
        view.importantForAccessibility = when {
            !ctx.mode.interactive -> View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            element.isCallControl || view is TextElementView -> View.IMPORTANT_FOR_ACCESSIBILITY_YES
            else -> View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    }

    private fun phoneText(c: ElementContent.PhoneNumber, values: DynamicValues): String {
        val label = values.numberLabel
        return if (c.showLabel && label.isNotEmpty() && values.phoneNumber.isNotEmpty()) {
            "${values.phoneNumber} \u2022 $label"
        } else {
            values.phoneNumber
        }
    }

    private fun bindPhoto(view: ClippedImageView, c: ElementContent.ContactPhoto, ctx: RenderContext) {
        view.circle = c.shape == PhotoShape.CIRCLE
        view.cornerRadius = if (c.shape == PhotoShape.ROUNDED) c.cornerRadius else 0f
        view.borderColor = c.borderColor
        view.borderWidthFraction = c.borderWidth
        view.placeholderColor = c.placeholderColor
        view.placeholderInitials = ctx.values.initials
        view.scaleType = ImageView.ScaleType.CENTER_CROP
        loadOnce(view, ctx.values.photoUri) { AssetLoader.loadPhoto(view, ctx.values.photoUri) }
        view.invalidate()
    }

    private fun bindImage(view: ClippedImageView, c: ElementContent.Image, ctx: RenderContext) {
        view.circle = false
        view.cornerRadius = c.cornerRadius
        view.placeholderColor = null
        view.scaleType = if (c.scaleMode == ScaleMode.FILL) {
            ImageView.ScaleType.CENTER_CROP
        } else {
            ImageView.ScaleType.FIT_CENTER
        }
        view.scaleX = if (c.flipHorizontal) -1f else 1f
        view.scaleY = if (c.flipVertical) -1f else 1f
        val asset = ctx.assets[c.assetId]
        val animate = asset?.animated == true && ctx.allowAnimation()
        loadOnce(view, listOf(asset?.file, c.crop, animate)) { AssetLoader.loadAsset(view, asset, c.crop, animate) }
        view.invalidate()
    }

    private fun bindSticker(view: ClippedImageView, c: ElementContent.Sticker, ctx: RenderContext) {
        view.circle = false
        view.cornerRadius = 0f
        view.placeholderColor = null
        view.scaleType = ImageView.ScaleType.FIT_CENTER
        view.scaleX = if (c.flipHorizontal) -1f else 1f
        if (c.assetId != null) {
            val asset = ctx.assets[c.assetId]
            val animate = asset?.animated == true && ctx.allowAnimation()
            loadOnce(view, listOf(asset?.file, animate)) {
                AssetLoader.loadAsset(view, asset, com.ekaai.callcanvas.design.CropRect(), animate)
            }
            if (c.tint != null) view.setColorFilter(c.tint) else view.clearColorFilter()
        } else {
            loadOnce(view, c.builtInId) {
                AssetLoader.clear(view)
                view.setImageDrawable(
                    ContextCompat.getDrawable(view.context, Stickers.drawableRes(c.builtInId))?.mutate(),
                )
            }
            val drawable = view.drawable
            if (c.tint != null) drawable?.setTint(c.tint) else drawable?.setTintList(null)
        }
    }

    /** Skips reloading when the source did not change, so editor updates do not flicker. */
    private inline fun loadOnce(view: View, key: Any?, load: () -> Unit) {
        val wrapped = LoadKey(key)
        if (view.getTag(R.id.cc_load_key) == wrapped) return
        view.setTag(R.id.cc_load_key, wrapped)
        load()
    }

    private data class LoadKey(val key: Any?)
}
