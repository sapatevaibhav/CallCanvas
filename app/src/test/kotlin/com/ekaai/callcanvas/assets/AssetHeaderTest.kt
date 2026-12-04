package com.ekaai.callcanvas.assets

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssetHeaderTest {
    @Test
    fun detectsGifHeader() {
        assertTrue(AssetRepository.isGifHeader("GIF89a...".toByteArray()))
        assertTrue(AssetRepository.isGifHeader("GIF87a...".toByteArray()))
        assertFalse(AssetRepository.isGifHeader("PNG".toByteArray()))
    }

    @Test
    fun detectsStaticAndAnimatedWebpHeaders() {
        val staticWebp = "RIFF\u0000\u0000\u0000\u0000WEBPVP8 \u0000\u0000\u0000\u0000".toByteArray()
        assertTrue(AssetRepository.isWebpHeader(staticWebp))
        assertFalse(AssetRepository.isAnimatedWebpHeader(staticWebp))

        val animatedVp8x = ByteArray(24)
        "RIFF".toByteArray().copyInto(animatedVp8x, 0)
        "WEBP".toByteArray().copyInto(animatedVp8x, 8)
        "VP8X".toByteArray().copyInto(animatedVp8x, 12)
        animatedVp8x[20] = 0x02 // animation flag
        assertTrue(AssetRepository.isWebpHeader(animatedVp8x))
        assertTrue(AssetRepository.isAnimatedWebpHeader(animatedVp8x))

        val staticVp8x = animatedVp8x.copyOf().apply { this[20] = 0x10 } // alpha only, no animation
        assertTrue(AssetRepository.isWebpHeader(staticVp8x))
        assertFalse(AssetRepository.isAnimatedWebpHeader(staticVp8x))
    }
}
