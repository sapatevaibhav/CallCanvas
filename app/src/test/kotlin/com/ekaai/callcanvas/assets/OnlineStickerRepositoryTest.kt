package com.ekaai.callcanvas.assets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineStickerRepositoryTest {
    @Test
    fun parseResponseFiltersOutGifsAndDecodesNames() {
        val json = """
            {
              "page": 1,
              "nextPage": 2,
              "items": [
                {
                  "slug": "8410-jeff-s-love",
                  "name": "JEFF&#039;S LOVE &amp; Joy",
                  "image": "https://cdn.stickers.gg/stickers/8410-jeff-s-love.gif",
                  "type": "gif"
                },
                {
                  "slug": "1754-lotte-in-love",
                  "name": "Lotte&#39;s Love",
                  "image": "https://cdn.stickers.gg/stickers/1754-lotte-in-love.png",
                  "type": "png"
                },
                {
                  "slug": "1234-webp-sticker",
                  "name": "WebP Sticker",
                  "image": "https://cdn.stickers.gg/stickers/1234-webp-sticker.webp",
                  "type": "webp"
                },
                {
                  "slug": "9999-insecure",
                  "name": "Insecure",
                  "image": "http://cdn.stickers.gg/stickers/9999.png",
                  "type": "png"
                },
                {
                  "slug": "5555-gif-by-ext",
                  "name": "Hidden GIF",
                  "image": "https://cdn.stickers.gg/stickers/5555.GIF?v=1",
                  "type": ""
                }
              ]
            }
        """.trimIndent()

        val page = OnlineStickerRepository.parseResponse(json)
        assertEquals(2, page.nextPage)
        assertEquals(2, page.items.size)
        assertEquals("Lotte's Love", page.items[0].name)
        assertEquals("png", page.items[0].type)
        assertEquals("WebP Sticker", page.items[1].name)
        assertEquals("webp", page.items[1].type)
    }

    @Test
    fun parseSearchResponseHandlesNullNextPage() {
        val json = """{"q":"heart","items":[]}"""
        val page = OnlineStickerRepository.parseResponse(json)
        assertTrue(page.items.isEmpty())
        assertNull(page.nextPage)
    }

    @Test
    fun gifDetectionChecksTypeAndExtension() {
        assertTrue(OnlineStickerRepository.isGifSticker("gif", "https://example.com/a.png"))
        assertTrue(OnlineStickerRepository.isGifSticker("png", "https://example.com/a.gif"))
        assertTrue(OnlineStickerRepository.isGifSticker("", "https://example.com/a.gif?size=1"))
        assertFalse(OnlineStickerRepository.isGifSticker("webp", "https://example.com/a.webp"))
        assertFalse(OnlineStickerRepository.isGifSticker("png", "https://example.com/a.png"))
    }
}
