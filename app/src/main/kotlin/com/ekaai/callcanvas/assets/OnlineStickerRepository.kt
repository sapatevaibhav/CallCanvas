package com.ekaai.callcanvas.assets

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

data class OnlineSticker(
    val slug: String,
    val name: String,
    val imageUrl: String,
    val type: String,
)

data class StickerPage(
    val items: List<OnlineSticker>,
    val nextPage: Int?,
)

/**
 * Fetches online stickers (PNG/WebP/JPG only, excluding GIFs) from StickersAPI using Android's built-in
 * [HttpURLConnection] and `org.json` so zero third-party networking dependencies are added.
 */
object OnlineStickerRepository {
    private const val BASE_URL = "https://stickerapi.sbs/api"
    private const val TIMEOUT_MS = 10_000
    private const val DEFAULT_SEARCH_LIMIT = 50
    private const val MAX_DOWNLOAD_BYTES = 10L * 1024 * 1024
    private const val MAX_CACHE_ENTRIES = 40
    private const val HTTP_OK_START = 200
    private const val HTTP_OK_END = 299

    private val cache = ConcurrentHashMap<String, StickerPage>()

    @Throws(IOException::class)
    fun fetchPopular(page: Int = 1): StickerPage {
        val safePage = page.coerceAtLeast(1)
        val key = "popular:$safePage"
        cache[key]?.let { return it }
        val url = "$BASE_URL/stickers?sort=downloads&page=$safePage"
        val parsed = parseResponse(getString(url))
        cachePut(key, parsed)
        return parsed
    }

    @Throws(IOException::class)
    fun search(query: String, limit: Int = DEFAULT_SEARCH_LIMIT): StickerPage {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return fetchPopular(1)
        val key = "search:${trimmed.lowercase()}:$limit"
        cache[key]?.let { return it }
        val encoded = URLEncoder.encode(trimmed, Charsets.UTF_8.name())
        val url = "$BASE_URL/search?q=$encoded&limit=$limit"
        val parsed = parseResponse(getString(url))
        cachePut(key, parsed)
        return parsed
    }

    @Throws(IOException::class)
    fun downloadToTempFile(url: String, cacheDir: File): File {
        if (!url.startsWith("https://")) throw IOException("Unsupported sticker URL")
        val connection = openConnection(url)
        return try {
            val code = connection.responseCode
            if (code !in HTTP_OK_START..HTTP_OK_END) throw IOException("HTTP $code")
            val temp = File.createTempFile("cc_sticker_", ".tmp", cacheDir)
            copyWithLimit(connection, temp)
            temp
        } finally {
            connection.disconnect()
        }
    }

    private fun copyWithLimit(connection: HttpURLConnection, temp: File) {
        connection.inputStream.use { input ->
            FileOutputStream(temp).use { output -> streamLimited(input, output, temp, MAX_DOWNLOAD_BYTES) }
        }
    }

    fun parseResponse(jsonText: String): StickerPage {
        val root = try {
            Json.parseToJsonElement(jsonText).jsonObject
        } catch (e: SerializationException) {
            throw IOException("Invalid sticker response", e)
        } catch (e: IllegalArgumentException) {
            throw IOException("Invalid sticker response", e)
        }
        val itemsArray = root["items"]?.jsonArray ?: return StickerPage(emptyList(), null)
        val items = ArrayList<OnlineSticker>(itemsArray.size)
        for (element in itemsArray) {
            (element as? JsonObject)?.let(::parseItem)?.let(items::add)
        }
        val nextPage = root["nextPage"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 }
        return StickerPage(items = items, nextPage = nextPage)
    }

    private fun parseItem(obj: JsonObject): OnlineSticker? {
        val imageUrl = obj["image"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val type = obj["type"]?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
        val valid = imageUrl.startsWith("https://") && !isGifSticker(type, imageUrl)
        if (!valid) return null
        val slug = obj["slug"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: imageUrl
        val rawName = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val name = decodeStickerHtmlEntities(rawName).ifBlank { slug }
        return OnlineSticker(slug = slug, name = name, imageUrl = imageUrl, type = type)
    }

    internal fun isGifSticker(type: String, imageUrl: String): Boolean {
        if (type.equals("gif", ignoreCase = true)) return true
        val pathOnly = imageUrl.substringBefore('?').substringBefore('#')
        return pathOnly.endsWith(".gif", ignoreCase = true)
    }

    private fun cachePut(key: String, page: StickerPage) {
        if (cache.size >= MAX_CACHE_ENTRIES) cache.clear()
        cache[key] = page
    }

    private fun getString(url: String): String {
        val connection = openConnection(url)
        return try {
            val code = connection.responseCode
            if (code !in HTTP_OK_START..HTTP_OK_END) {
                throw IOException("HTTP $code")
            }
            connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun openConnection(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            requestMethod = "GET"
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "CallCanvas/1.0")
        }
}

private fun streamLimited(input: java.io.InputStream, output: FileOutputStream, temp: File, maxBytes: Long) {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var total = 0L
    var read = input.read(buffer)
    while (read >= 0) {
        total += read
        if (total > maxBytes) {
            temp.delete()
            throw IOException("Sticker too large")
        }
        output.write(buffer, 0, read)
        read = input.read(buffer)
    }
}

private fun decodeStickerHtmlEntities(text: String): String = text
    .replace("&#039;", "'")
    .replace("&#39;", "'")
    .replace("&amp;", "&")
    .replace("&quot;", "\"")
    .replace("&lt;", "<")
    .replace("&gt;", ">")
