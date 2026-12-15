package com.ekaai.callcanvas.design

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignJsonTest {
    private val json = DesignJson.default

    private fun everyElementType() = DesignDocument(
        id = "d1",
        name = "All types",
        background = Background.Gradient(listOf(1, 2, 3), angle = 45f, radial = true),
        createdAt = 10,
        updatedAt = 20,
        elements = listOf(
            DesignElement(
                "t",
                Frame(0.1f, 0.1f, 0.5f, 0.1f, 15f),
                ElementContent.Text("Hello नमस्ते", TextStyle(weight = 700, strokeWidth = 0.1f)),
            ),
            DesignElement("n", Frame(0f, 0f, 1f, 0.1f), ElementContent.CallerName()),
            DesignElement("p", Frame(0f, 0f, 1f, 0.1f), ElementContent.PhoneNumber(showLabel = false)),
            DesignElement("ph", Frame(0f, 0f, 0.3f, 0.1f), ElementContent.ContactPhoto(PhotoShape.ROUNDED)),
            DesignElement(
                "i",
                Frame(0f, 0f, 0.3f, 0.1f),
                ElementContent.Image("asset1", CropRect(0.1f, 0.2f, 0.9f, 0.8f), flipHorizontal = true),
            ),
            DesignElement("s", Frame(0f, 0f, 0.3f, 0.1f), ElementContent.Sticker(builtInId = "heart", tint = 5)),
            DesignElement(
                "dr",
                Frame(0f, 0f, 1f, 1f),
                ElementContent.Drawing(listOf(Stroke(listOf(0.1f, 0.2f, 0.3f, 0.4f), eraser = true))),
            ),
            DesignElement("sh", Frame(0f, 0f, 0.3f, 0.1f), ElementContent.Shape(ShapeKind.STAR, fillColor2 = 7)),
            DesignElement("a", Frame(0f, 0f, 0.2f, 0.1f), ElementContent.CallButton(CallAction.ANSWER)),
            DesignElement(
                "r",
                Frame(0f, 0f, 0.2f, 0.1f),
                ElementContent.CallButton(
                    CallAction.REJECT,
                    ButtonStyle(ButtonShape.PILL, 1, icon = IconIds.CLOSE, label = "No"),
                ),
            ),
            DesignElement(
                "sw",
                Frame(0f, 0f, 0.8f, 0.1f),
                ElementContent.SwipeControl(SwipeOrientation.VERTICAL, answerAtEnd = false),
                locked = true,
                opacity = 0.5f,
            ),
            DesignElement(
                "rad",
                Frame(0.1f, 0.5f, 0.7f, 0.35f),
                ElementContent.SwipeControl(
                    SwipeOrientation.RADIAL,
                    handleRingColor = 0xFFFFFFFF.toInt(),
                    endArcs = true,
                ),
            ),
        ),
    )

    @Test
    fun roundTripKeepsEveryElementType() {
        val original = everyElementType()
        assertEquals(original, json.decode(json.encode(original)))
    }

    @Test
    fun encodedDocumentUsesTypeDiscriminator() {
        val text = json.encode(everyElementType())
        assertTrue(text.contains("\"type\":\"swipe\""))
        assertTrue(text.contains("\"schemaVersion\":1"))
    }

    @Test
    fun unknownKeysAreIgnored() {
        val text = """
            {"id":"x","name":"N","future":true,"elements":[{"id":"e",
            "frame":{"x":0,"y":0,"width":0.2,"height":0.1,"extra":1},"content":{"type":"caller_name"}}]}
        """.trimIndent()
        val doc = json.decode(text)
        assertEquals("x", doc.id)
        assertTrue(doc.elements.single().content is ElementContent.CallerName)
    }

    @Test(expected = UnsupportedSchemaException::class)
    fun newerSchemaIsRejected() {
        json.decode("""{"id":"x","name":"N","schemaVersion":99}""")
    }

    @Test
    fun malformedInputReturnsNullFromDecodeOrNull() {
        assertNull(json.decodeOrNull("not json"))
        assertNull(
            json.decodeOrNull("""{"id":"x","name":"N","elements":[{"id":"e","content":{"type":"teleporter"}}]}"""),
        )
    }

    @Test
    fun migrationsRunInOrderUpToCurrentVersion() {
        // Simulates a future v3 app reading a v1 document: v1 called the name "title", v2 renamed it.
        val migrations = mapOf(
            1 to SchemaMigration { raw -> JsonObject(raw - "title" + ("name" to raw["title"]!!)) },
            2 to SchemaMigration { raw -> JsonObject(raw + ("sourcePresetId" to JsonPrimitive("migrated"))) },
        )
        val future = DesignJson(migrations, currentVersion = 3)
        val doc = future.decode("""{"id":"x","title":"Old name","schemaVersion":1}""")
        assertEquals("Old name", doc.name)
        assertEquals("migrated", doc.sourcePresetId)
        assertEquals(3, doc.schemaVersion)
    }

    @Test(expected = UnsupportedSchemaException::class)
    fun missingMigrationIsRejected() {
        DesignJson(emptyMap(), currentVersion = 2).decode("""{"id":"x","name":"N","schemaVersion":1}""")
    }

    @Test
    fun assetIdsCollectsBackgroundImagesAndStickers() {
        val doc = everyElementType().copy(background = Background.Image("bg"))
        assertEquals(setOf("bg", "asset1"), doc.assetIds())
    }
}
