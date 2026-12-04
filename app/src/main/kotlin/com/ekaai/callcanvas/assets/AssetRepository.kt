package com.ekaai.callcanvas.assets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import com.ekaai.callcanvas.data.AssetEntity
import com.ekaai.callcanvas.data.CallCanvasDatabase
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

enum class AssetKind(val dir: String) {
    IMAGE("images"),
    STICKER("stickers"),
    ANIMATION("animations"),
}

/**
 * Imported media copied into app-private storage under `files/callcanvas/assets`. Assets are shared between designs
 * and only deleted when no saved design references them. Blocking, call off the main thread.
 */
@Suppress("TooManyFunctions")
class AssetRepository(
    context: Context,
    db: CallCanvasDatabase,
    /** Storage root, the app files directory outside tests. */
    private val filesDir: File = context.filesDir,
) {
    private val dao = db.assetDao()
    private val resolver = context.applicationContext.contentResolver

    fun file(asset: AssetEntity) = File(filesDir, asset.relativePath)

    fun get(id: String) = dao.get(id)

    fun fileFor(id: String): File? = dao.get(id)?.let(::file)

    fun exists(id: String) = fileFor(id)?.exists() == true

    fun list(kind: AssetKind? = null) = if (kind == null) dao.getAll() else dao.getByKind(kind.name)

    /**
     * Copies [uri] into managed storage. Supports PNG, JPEG, WebP (static and animated), GIF, BMP, HEIC/HEIF and AVIF.
     * Animated GIFs and animated WebPs are kept byte for byte so they keep animating. Static WebPs within
     * [MAX_DIMENSION] are also kept byte for byte; other static images are decoded, downscaled if needed and stored
     * as PNG (when transparent) or JPEG (when opaque).
     */
    @Throws(IOException::class)
    fun import(uri: Uri, requestedKind: AssetKind): AssetEntity {
        val header = readHeader(uri)
        val isGif = isGifHeader(header)
        val isWebp = isWebpHeader(header)
        val isAnimatedWebp = isWebp && isAnimatedWebpHeader(header)
        val bounds = probeBounds(uri)

        val id = UUID.randomUUID().toString()
        val animated = isGif || isAnimatedWebp
        val kind = when {
            isGif -> AssetKind.ANIMATION
            isAnimatedWebp && requestedKind != AssetKind.STICKER -> AssetKind.ANIMATION
            else -> requestedKind
        }
        val dir = File(filesDir, "$ROOT/${kind.dir}").apply { mkdirs() }

        val stored = when {
            isGif -> {
                val target = copyRaw(uri, File(dir, "$id.gif"), MAX_ANIMATED_BYTES)
                StoredAsset(target, "image/gif", bounds.width, bounds.height)
            }
            isAnimatedWebp -> {
                val target = copyRaw(uri, File(dir, "$id.webp"), MAX_ANIMATED_BYTES)
                StoredAsset(target, "image/webp", bounds.width, bounds.height)
            }
            isWebp && maxOf(bounds.width, bounds.height) <= MAX_DIMENSION -> {
                val target = copyRaw(uri, File(dir, "$id.webp"), MAX_ANIMATED_BYTES)
                StoredAsset(target, "image/webp", bounds.width, bounds.height)
            }
            else -> copyStatic(uri, dir, id, bounds)
        }

        val asset = AssetEntity(
            id = id,
            kind = kind.name,
            relativePath = stored.file.relativeTo(filesDir).path,
            mimeType = stored.mimeType,
            width = stored.width,
            height = stored.height,
            sizeBytes = stored.file.length(),
            animated = animated,
            createdAt = System.currentTimeMillis(),
        )
        dao.insert(asset)
        return asset
    }

    private data class ImageBounds(val width: Int, val height: Int, val mimeType: String?)

    private data class StoredAsset(val file: File, val mimeType: String, val width: Int, val height: Int)

    private fun readHeader(uri: Uri): ByteArray {
        val buffer = ByteArray(HEADER_READ_BYTES)
        val count = resolver.openInputStream(uri)?.use { it.read(buffer) }
            ?: throw IOException("Cannot open $uri")
        return if (count <= 0) ByteArray(0) else buffer.copyOf(count)
    }

    private fun probeBounds(uri: Uri): ImageBounds {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        if (options.outWidth > 0 && options.outHeight > 0) {
            return ImageBounds(options.outWidth, options.outHeight, options.outMimeType)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val probed = probeWithImageDecoder(uri)
            if (probed != null) return probed
        }
        throw IOException("Not an image")
    }

    private fun probeWithImageDecoder(uri: Uri): ImageBounds? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        var width = 0
        var height = 0
        var mimeType: String? = null
        return try {
            val source = ImageDecoder.createSource(resolver, uri)
            val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                width = info.size.width
                height = info.size.height
                mimeType = info.mimeType
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSize(1, 1)
            }
            bitmap.recycle()
            if (width > 0 && height > 0) ImageBounds(width, height, mimeType) else null
        } catch (_: IOException) {
            null
        }
    }

    /** Copies raw bytes (animated GIF, animated WebP, or bounded static WebP) within [maxBytes]. */
    private fun copyRaw(uri: Uri, target: File, maxBytes: Long): File {
        val copied = resolver.openInputStream(uri)?.use { input ->
            FileOutputStream(target).use { output -> input.copyTo(output) }
        } ?: 0L
        if (copied > maxBytes) {
            target.delete()
            throw IOException("Image too large")
        }
        return target
    }

    /** Decodes with downsampling and stores as PNG (with alpha) or JPEG (opaque JPEG photos). */
    private fun copyStatic(uri: Uri, dir: File, id: String, bounds: ImageBounds): StoredAsset {
        val bitmap = decodeDownsampled(uri, bounds)
        val keepJpeg = !bitmap.hasAlpha() && bounds.mimeType == MIME_JPEG
        val encoded = if (keepJpeg) {
            EncodedFormat("jpg", MIME_JPEG, Bitmap.CompressFormat.JPEG, JPEG_QUALITY)
        } else {
            EncodedFormat("png", MIME_PNG, Bitmap.CompressFormat.PNG, PNG_QUALITY)
        }
        val target = File(dir, "$id.${encoded.ext}")
        val width = bitmap.width
        val height = bitmap.height
        FileOutputStream(target).use { bitmap.compress(encoded.compressFormat, encoded.quality, it) }
        bitmap.recycle()
        return StoredAsset(target, encoded.mime, width, height)
    }

    private data class EncodedFormat(
        val ext: String,
        val mime: String,
        val compressFormat: Bitmap.CompressFormat,
        val quality: Int,
    )

    private fun decodeDownsampled(uri: Uri, bounds: ImageBounds): Bitmap {
        val sample = sampleSize(bounds.width, bounds.height, MAX_DIMENSION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val source = ImageDecoder.createSource(resolver, uri)
                return ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    if (sample > 1) decoder.setTargetSampleSize(sample)
                }
            } catch (_: IOException) {
                // Fall back to BitmapFactory below.
            }
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("Cannot decode image")
    }

    /** Asset ids referenced by a design whose file or record is gone. */
    fun findMissing(assetIds: Collection<String>) = assetIds.filterNot(::exists)

    fun isReferenced(id: String) = dao.refCount(id) > 0

    /** Deletes an asset only when no design references it. */
    fun deleteIfUnused(id: String): Boolean {
        if (isReferenced(id)) return false
        dao.get(id)?.let { file(it).delete() }
        dao.delete(id)
        return true
    }

    /**
     * Removes assets that no saved design references. The grace period protects files imported into a design that
     * is still open in the editor and not saved yet. Also removes stray files without a record.
     */
    fun cleanUnused(gracePeriodMs: Long = CLEANUP_GRACE_MS): Int {
        val unused = dao.unreferenced(System.currentTimeMillis() - gracePeriodMs)
        unused.forEach { deleteIfUnused(it.id) }

        val known = dao.getAll().map { File(filesDir, it.relativePath).absolutePath }.toSet()
        val cutoff = System.currentTimeMillis() - gracePeriodMs
        AssetKind.entries.forEach { kind ->
            File(filesDir, "$ROOT/${kind.dir}").listFiles()
                ?.filter { it.absolutePath !in known && it.lastModified() < cutoff }
                ?.forEach { it.delete() }
        }
        return unused.size
    }

    companion object {
        const val ROOT = "callcanvas/assets"
        const val MAX_DIMENSION = 2048
        private const val PNG_QUALITY = 100
        private const val JPEG_QUALITY = 92
        const val MAX_GIF_BYTES = 15L * 1024 * 1024
        private const val MAX_ANIMATED_BYTES = MAX_GIF_BYTES
        const val CLEANUP_GRACE_MS = 24L * 60 * 60 * 1000
        private const val HEADER_READ_BYTES = 64
        private const val WEBP_SIGNATURE_OFFSET = 8
        private const val WEBP_MIN_HEADER_BYTES = 12
        private const val WEBP_VP8X_MIN_BYTES = 21
        private const val WEBP_CHUNK_OFFSET = 12
        private const val WEBP_FLAGS_OFFSET = 20
        private const val WEBP_ANIM_FLAG = 0x02
        private const val MIME_JPEG = "image/jpeg"
        private const val MIME_PNG = "image/png"
        private val GIF_HEADER = "GIF8".toByteArray()
        private val RIFF_HEADER = "RIFF".toByteArray()
        private val WEBP_SIGNATURE = "WEBP".toByteArray()
        private val VP8X_SIGNATURE = "VP8X".toByteArray()
        private val ANIM_SIGNATURE = "ANIM".toByteArray()

        fun isGifHeader(header: ByteArray): Boolean =
            header.size >= GIF_HEADER.size && header.copyOfRange(0, GIF_HEADER.size).contentEquals(GIF_HEADER)

        fun isWebpHeader(header: ByteArray): Boolean =
            header.size >= WEBP_MIN_HEADER_BYTES &&
                header.copyOfRange(0, RIFF_HEADER.size).contentEquals(RIFF_HEADER) &&
                header.copyOfRange(WEBP_SIGNATURE_OFFSET, WEBP_MIN_HEADER_BYTES).contentEquals(WEBP_SIGNATURE)

        fun isAnimatedWebpHeader(header: ByteArray): Boolean {
            if (!isWebpHeader(header)) return false
            if (header.size >= WEBP_VP8X_MIN_BYTES &&
                header.copyOfRange(WEBP_CHUNK_OFFSET, WEBP_CHUNK_OFFSET + VP8X_SIGNATURE.size)
                    .contentEquals(VP8X_SIGNATURE) &&
                (header[WEBP_FLAGS_OFFSET].toInt() and WEBP_ANIM_FLAG) != 0
            ) {
                return true
            }
            return containsBytes(header, ANIM_SIGNATURE)
        }

        private fun containsBytes(haystack: ByteArray, needle: ByteArray): Boolean {
            if (haystack.size < needle.size) return false
            for (i in 0..(haystack.size - needle.size)) {
                if (haystack.copyOfRange(i, i + needle.size).contentEquals(needle)) return true
            }
            return false
        }

        @Volatile
        private var instance: AssetRepository? = null

        fun get(context: Context): AssetRepository = instance ?: synchronized(this) {
            instance ?: AssetRepository(
                context.applicationContext,
                CallCanvasDatabase.get(context),
            ).also { instance = it }
        }

        fun sampleSize(width: Int, height: Int, maxDimension: Int): Int {
            var sample = 1
            while (maxOf(width, height) / sample > maxDimension) {
                sample *= 2
            }
            return sample
        }
    }
}
