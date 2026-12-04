package com.ekaai.callcanvas.render

import android.graphics.Bitmap
import android.widget.ImageView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.bitmap_recycle.BitmapPool
import com.bumptech.glide.load.resource.bitmap.BitmapTransformation
import com.ekaai.callcanvas.design.CropRect
import java.nio.ByteBuffer
import java.security.MessageDigest

/**
 * Loads images through Glide, which decodes off the main thread, downsamples to the view size and caches in memory.
 * Animated GIFs and WebPs animate only when [animate] is set; otherwise their first frame is shown.
 */
object AssetLoader {
    fun loadAsset(view: ImageView, asset: RenderAsset?, crop: CropRect, animate: Boolean) {
        if (!view.isUsable()) return
        if (asset == null) {
            clear(view)
            return
        }
        val glide = Glide.with(view)
        val isGif = asset.file.extension.equals("gif", ignoreCase = true)
        val request = when {
            asset.animated && animate && isGif -> glide.asGif().load(asset.file)
            asset.animated && animate && crop.isFull -> glide.asDrawable().load(asset.file)
            else -> glide.asBitmap().load(asset.file)
        }
        val transformed = if (crop.isFull) request else request.transform(CropTransformation(crop))
        transformed.into(view)
    }

    fun loadPhoto(view: ImageView, uri: String?) {
        if (!view.isUsable()) return
        if (uri.isNullOrEmpty()) {
            clear(view)
        } else {
            Glide.with(view).load(uri).centerCrop().into(view)
        }
    }

    fun clear(view: ImageView) {
        if (view.isUsable()) Glide.with(view).clear(view)
        view.setImageDrawable(null)
    }

    /** Glide throws when the hosting activity is already destroyed. */
    private fun ImageView.isUsable(): Boolean {
        val activity = context as? android.app.Activity ?: return true
        return !activity.isDestroyed
    }
}

/** Crops a normalised rectangle out of the source. Also applied to each GIF frame. */
class CropTransformation(private val crop: CropRect) : BitmapTransformation() {
    override fun transform(pool: BitmapPool, toTransform: Bitmap, outWidth: Int, outHeight: Int): Bitmap {
        val left = (crop.left * toTransform.width).toInt().coerceIn(0, toTransform.width - 1)
        val top = (crop.top * toTransform.height).toInt().coerceIn(0, toTransform.height - 1)
        val width = ((crop.right - crop.left) * toTransform.width).toInt().coerceIn(1, toTransform.width - left)
        val height = ((crop.bottom - crop.top) * toTransform.height).toInt().coerceIn(1, toTransform.height - top)
        return Bitmap.createBitmap(toTransform, left, top, width, height)
    }

    override fun updateDiskCacheKey(messageDigest: MessageDigest) {
        messageDigest.update(ID.toByteArray())
        val buffer = ByteBuffer.allocate(Float.SIZE_BYTES * CROP_VALUES)
        buffer.putFloat(crop.left).putFloat(crop.top).putFloat(crop.right).putFloat(crop.bottom)
        messageDigest.update(buffer.array())
    }

    override fun equals(other: Any?) = other is CropTransformation && other.crop == crop

    override fun hashCode() = 31 * ID.hashCode() + crop.hashCode()

    companion object {
        private const val CROP_VALUES = 4
        private const val ID = "com.ekaai.callcanvas.CropTransformation"
    }
}
