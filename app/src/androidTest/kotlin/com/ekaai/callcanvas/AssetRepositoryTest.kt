package com.ekaai.callcanvas

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ekaai.callcanvas.assets.AssetKind
import com.ekaai.callcanvas.assets.AssetRepository
import com.ekaai.callcanvas.data.CallCanvasDatabase
import com.ekaai.callcanvas.data.DesignRepository
import com.ekaai.callcanvas.design.DesignElement
import com.ekaai.callcanvas.design.ElementContent
import com.ekaai.callcanvas.design.Frame
import com.ekaai.callcanvas.render.RenderAssets
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class AssetRepositoryTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: CallCanvasDatabase
    private lateinit var assets: AssetRepository
    private lateinit var designs: DesignRepository
    private val created = mutableListOf<File>()

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, CallCanvasDatabase::class.java).build()
        // Separate root so the cleanup test never touches the app's real assets.
        assets = AssetRepository(context, db, File(context.cacheDir, "asset-test").apply { mkdirs() })
        designs = DesignRepository(db)
    }

    @After
    fun tearDown() {
        assets.list().forEach { assets.file(it).delete() }
        created.forEach { it.delete() }
        File(context.cacheDir, "asset-test").deleteRecursively()
        db.close()
    }

    private fun pngUri(width: Int, height: Int): Uri {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.TRANSPARENT)
            setPixel(0, 0, Color.RED)
        }
        val file = File(context.cacheDir, "test-${System.nanoTime()}.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        created += file
        return Uri.fromFile(file)
    }

    private fun webpUri(width: Int, height: Int, transparent: Boolean = true): Uri {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(if (transparent) Color.TRANSPARENT else Color.BLUE)
            setPixel(0, 0, Color.RED)
        }
        val file = File(context.cacheDir, "test-${System.nanoTime()}.webp")
        val format = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSLESS
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }
        FileOutputStream(file).use { bitmap.compress(format, 100, it) }
        created += file
        return Uri.fromFile(file)
    }

    private fun jpgUri(width: Int, height: Int): Uri {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
            setPixel(0, 0, Color.RED)
        }
        val file = File(context.cacheDir, "test-${System.nanoTime()}.jpg")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        created += file
        return Uri.fromFile(file)
    }

    private fun gifUri(): Uri {
        // Smallest valid 1x1 GIF.
        val bytes = byteArrayOf(
            0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0x01, 0x00, 0x01, 0x00, 0x80.toByte(), 0x00, 0x00,
            0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(),
            0x00, 0x00, 0x00, 0x21, 0xF9.toByte(), 0x04, 0x01, 0x00, 0x00, 0x00, 0x00, 0x2C, 0x00, 0x00, 0x00, 0x00,
            0x01, 0x00, 0x01, 0x00, 0x00, 0x02, 0x02, 0x44, 0x01, 0x00, 0x3B,
        )
        val file = File(context.cacheDir, "test-${System.nanoTime()}.gif").apply { writeBytes(bytes) }
        created += file
        return Uri.fromFile(file)
    }

    @Test
    fun importsTransparentPngIntoManagedStorage() {
        val asset = assets.import(pngUri(40, 20), AssetKind.STICKER)
        val file = assets.file(asset)
        assertTrue(file.exists())
        assertTrue(file.path.contains("callcanvas/assets/stickers"))
        assertEquals(40, asset.width)
        assertEquals(20, asset.height)
        assertFalse(asset.animated)
        val decoded = BitmapFactory.decodeFile(file.path)
        assertTrue(decoded.hasAlpha())
        assertEquals(Color.TRANSPARENT, decoded.getPixel(10, 10))
    }

    @Test
    fun importsStaticWebpIntoManagedStorage() {
        val asset = assets.import(webpUri(40, 20), AssetKind.STICKER)
        val file = assets.file(asset)
        assertTrue(file.exists())
        assertTrue(file.name.endsWith(".webp"))
        assertEquals("image/webp", asset.mimeType)
        assertEquals(40, asset.width)
        assertEquals(20, asset.height)
        assertFalse(asset.animated)
        val decoded = BitmapFactory.decodeFile(file.path)
        assertTrue(decoded.hasAlpha())
        assertEquals(Color.TRANSPARENT, decoded.getPixel(10, 10))
    }

    @Test
    fun importsJpegAsCompactJpeg() {
        val asset = assets.import(jpgUri(60, 40), AssetKind.IMAGE)
        val file = assets.file(asset)
        assertTrue(file.exists())
        assertTrue(file.name.endsWith(".jpg"))
        assertEquals("image/jpeg", asset.mimeType)
        assertEquals(60, asset.width)
        assertEquals(40, asset.height)
        assertFalse(asset.animated)
    }

    @Test
    fun gifIsKeptAnimatedRegardlessOfRequestedKind() {
        val asset = assets.import(gifUri(), AssetKind.IMAGE)
        assertTrue(asset.animated)
        assertEquals(AssetKind.ANIMATION.name, asset.kind)
        assertTrue(assets.file(asset).name.endsWith(".gif"))
    }

    @Test
    fun largeImagesAreDownscaled() {
        val asset = assets.import(pngUri(5000, 100), AssetKind.IMAGE)
        assertTrue(asset.width <= AssetRepository.MAX_DIMENSION)
    }

    @Test(expected = IOException::class)
    fun nonImagesAreRejected() {
        val file = File(context.cacheDir, "not-image.txt").apply { writeText("hello") }
        created += file
        assets.import(Uri.fromFile(file), AssetKind.IMAGE)
    }

    @Test
    fun referencedAssetsSurviveCleanup() {
        val used = assets.import(pngUri(10, 10), AssetKind.IMAGE)
        val unused = assets.import(pngUri(10, 10), AssetKind.IMAGE)
        val design = designs.createBlank("D")
        designs.save(
            design.copy(
                elements = design.elements + DesignElement(
                    "i",
                    Frame(0f, 0f, 0.2f, 0.1f),
                    ElementContent.Image(used.id),
                ),
            ),
        )

        assertFalse(assets.deleteIfUnused(used.id))
        assertEquals(1, assets.cleanUnused(gracePeriodMs = -1))
        assertTrue(assets.exists(used.id))
        assertFalse(assets.exists(unused.id))
    }

    @Test
    fun missingFilesAreDetectedAndNotResolved() {
        val asset = assets.import(pngUri(10, 10), AssetKind.IMAGE)
        assets.file(asset).delete()
        assertEquals(listOf(asset.id), assets.findMissing(listOf(asset.id)))
        val design = designs.createBlank("D")
        val withImage = design.copy(
            elements = design.elements + DesignElement("i", Frame(0f, 0f, 0.2f, 0.1f), ElementContent.Image(asset.id)),
        )
        assertEquals(null, RenderAssets.resolve(withImage, assets)[asset.id])
    }
}
