package com.ekaai.callcanvas.assets

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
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
     * Copies [uri] into managed storage. Static images larger than [MAX_DIMENSION] are downscaled and re-encoded as
     * PNG so transparency survives. GIFs are kept byte for byte so they still animate.
     */
    @Throws(IOException::class)
    fun import(uri: Uri, requestedKind: AssetKind): AssetEntity {
        val isGif = isGif(uri)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Not an image")

        val id = UUID.randomUUID().toString()
        val kind = if (isGif) AssetKind.ANIMATION else requestedKind
        val dir = File(filesDir, "$ROOT/${kind.dir}").apply { mkdirs() }
        val (target, size) = if (isGif) {
            copyGif(uri, File(dir, "$id.gif")) to (bounds.outWidth to bounds.outHeight)
        } else {
            copyStatic(uri, File(dir, "$id.png"), bounds)
        }

        val asset = AssetEntity(
            id = id,
            kind = kind.name,
            relativePath = target.relativeTo(filesDir).path,
            mimeType = if (isGif) "image/gif" else "image/png",
            width = size.first,
            height = size.second,
            sizeBytes = target.length(),
            animated = isGif,
            createdAt = System.currentTimeMillis(),
        )
        dao.insert(asset)
        return asset
    }

    private fun isGif(uri: Uri): Boolean {
        val header = ByteArray(GIF_HEADER.size)
        val headerLength = resolver.openInputStream(uri)?.use { it.read(header) }
            ?: throw IOException("Cannot open $uri")
        return headerLength == header.size && header.contentEquals(GIF_HEADER)
    }

    /** GIFs are copied byte for byte so they keep animating. */
    private fun copyGif(uri: Uri, target: File): File {
        val copied = resolver.openInputStream(uri)?.use { input ->
            FileOutputStream(target).use { output -> input.copyTo(output) }
        } ?: 0L
        if (copied > MAX_GIF_BYTES) {
            target.delete()
            throw IOException("GIF too large")
        }
        return target
    }

    /** Decodes with downsampling and stores as PNG. Returns the file and the stored size. */
    private fun copyStatic(uri: Uri, target: File, bounds: BitmapFactory.Options): Pair<File, Pair<Int, Int>> {
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, MAX_DIMENSION)
        }
        val bitmap = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("Cannot decode image")
        val size = bitmap.width to bitmap.height
        FileOutputStream(target).use { bitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY, it) }
        bitmap.recycle()
        return target to size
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
        const val MAX_GIF_BYTES = 15L * 1024 * 1024
        const val CLEANUP_GRACE_MS = 24L * 60 * 60 * 1000
        private val GIF_HEADER = "GIF8".toByteArray()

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
