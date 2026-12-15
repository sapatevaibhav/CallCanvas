package com.ekaai.callcanvas.design

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignValidatorTest {
    private val answer = DesignElement("a", Frame(0.6f, 0.8f, 0.2f, 0.1f), ElementContent.CallButton(CallAction.ANSWER))
    private val reject = DesignElement("r", Frame(0.2f, 0.8f, 0.2f, 0.1f), ElementContent.CallButton(CallAction.REJECT))

    private fun doc(vararg elements: DesignElement, background: Background = Background.Solid()) =
        DesignDocument(id = "d", name = "D", elements = elements.toList(), background = background)

    private fun issues(result: ValidationResult) = result.issues.map { it.type }.toSet()

    @Test
    fun validDesignIsClean() {
        val result = DesignValidator().validate(doc(answer, reject))
        assertTrue(result.issues.toString(), result.isClean)
    }

    @Test
    fun missingControlsAreAdded() {
        val result = DesignValidator().validate(
            doc(DesignElement("t", Frame(0f, 0f, 0.5f, 0.1f), ElementContent.Text("x"))),
        )
        assertTrue(DesignValidator.canAnswer(result.document.elements))
        assertTrue(DesignValidator.canReject(result.document.elements))
        assertEquals(setOf(IssueType.MISSING_ANSWER_CONTROL, IssueType.MISSING_REJECT_CONTROL), issues(result))
    }

    @Test
    fun swipeControlProvidesBothActions() {
        val swipe = DesignElement("s", Frame(0.1f, 0.8f, 0.8f, 0.08f), ElementContent.SwipeControl())
        val result = DesignValidator().validate(doc(swipe))
        assertTrue(result.isClean)
        assertEquals(1, result.document.elements.size)
    }

    @Test
    fun invalidNumbersAreClamped() {
        val broken = DesignElement(
            "t",
            Frame(Float.NaN, 5f, -1f, Float.POSITIVE_INFINITY, 720f),
            ElementContent.Text("x", TextStyle(size = Float.NaN, weight = 1234, lineHeight = -3f)),
            opacity = 7f,
        )
        val el = DesignValidator().validate(doc(broken, answer, reject)).document.element("t")!!
        assertTrue(el.frame.x.isFinite())
        assertTrue(el.frame.width >= DesignValidator.MIN_SIZE && el.frame.height <= DesignValidator.MAX_SIZE)
        assertTrue(el.frame.y <= 1f)
        assertEquals(0f, el.frame.rotation, 0.001f)
        assertEquals(1f, el.opacity, 0f)
        val style = (el.content as ElementContent.Text).style
        assertEquals(900, style.weight)
        assertTrue(style.size.isFinite())
        assertTrue(style.lineHeight >= 0.6f)
    }

    @Test
    fun hiddenOrOffscreenControlsAreRestored() {
        val hidden = answer.copy(hidden = true, opacity = 0f, frame = Frame(3f, 3f, 0.2f, 0.1f))
        val result = DesignValidator().validate(doc(hidden, reject))
        val restored = result.document.element("a")!!
        assertFalse(restored.hidden)
        assertTrue(restored.opacity >= DesignValidator.MIN_CONTROL_OPACITY)
        assertTrue(restored.frame.centerX in 0f..1f && restored.frame.centerY in 0f..1f)
        assertTrue(IssueType.HIDDEN_CALL_CONTROL in issues(result))
    }

    @Test
    fun duplicateIdsAreReplaced() {
        val result = DesignValidator().validate(doc(answer, answer.copy(), reject))
        assertEquals(3, result.document.elements.map { it.id }.toSet().size)
        assertTrue(IssueType.DUPLICATE_ID in issues(result))
    }

    @Test
    fun missingAssetsAreRemovedAndBackgroundFallsBack() {
        val image = DesignElement("i", Frame(0f, 0f, 0.5f, 0.2f), ElementContent.Image("gone"))
        val sticker = DesignElement("s", Frame(0f, 0f, 0.5f, 0.2f), ElementContent.Sticker(assetId = "here"))
        val validator = DesignValidator { it == "here" }
        val result = validator.validate(
            doc(image, sticker, answer, reject, background = Background.Image("gone", fallbackColor = 42)),
        )
        assertEquals(null, result.document.element("i"))
        assertTrue(result.document.element("s") != null)
        assertEquals(Background.Solid(42), result.document.background)
        assertTrue(result.hasMissingAssets)
    }

    @Test
    fun elementCountIsCappedButControlsKept() {
        val many = (0 until DesignValidator.MAX_ELEMENTS + 50).map {
            DesignElement("e$it", Frame(0f, 0f, 0.1f, 0.1f), ElementContent.Shape())
        }
        val result = DesignValidator().validate(doc(*(many + answer + reject).toTypedArray()))
        assertEquals(DesignValidator.MAX_ELEMENTS, result.document.elements.size)
        assertTrue(
            DesignValidator.canAnswer(result.document.elements) && DesignValidator.canReject(result.document.elements),
        )
    }

    @Test
    fun drawingPointsAreBudgeted() {
        // Each stroke holds half the point budget, so only the first two fit. Odd coordinate lists are trimmed.
        val half = Stroke(List(DesignValidator.MAX_DRAWING_POINTS) { 0.5f } + 0.1f)
        val drawing = DesignElement("d", Frame(0f, 0f, 1f, 1f), ElementContent.Drawing(listOf(half, half, half)))
        val validated = DesignValidator().validate(doc(drawing, answer, reject)).document
        val strokes = (validated.element("d")!!.content as ElementContent.Drawing).strokes
        assertEquals(2, strokes.size)
        assertEquals(DesignValidator.MAX_DRAWING_POINTS * 2, strokes.sumOf { it.points.size })
    }

    @Test
    fun gradientWithOneColourBecomesSolid() {
        val result = DesignValidator().validate(doc(answer, reject, background = Background.Gradient(listOf(9))))
        assertEquals(Background.Solid(9), result.document.background)
    }

    @Test
    fun layerOrderIsPreserved() {
        val shapes = (0 until 5).map { DesignElement("s$it", Frame(0f, 0f, 0.1f, 0.1f), ElementContent.Shape()) }
        val result = DesignValidator().validate(doc(*(shapes + answer + reject).toTypedArray()))
        assertEquals(listOf("s0", "s1", "s2", "s3", "s4", "a", "r"), result.document.elements.map { it.id })
    }

    @Test
    fun rotationIsNormalised() {
        assertEquals(-90f, DesignValidator.normalizeRotation(270f), 0.001f)
        assertEquals(180f, DesignValidator.normalizeRotation(-180f), 0.001f)
        assertEquals(10f, DesignValidator.normalizeRotation(730f), 0.001f)
    }

    @Test
    fun tinyCallControlsAreEnlargedAroundTheirCentre() {
        val tiny = answer.copy(frame = Frame.centered(0.5f, 0.5f, 0.02f, 0.01f))
        val tinySwipe = DesignElement("s", Frame.centered(0.5f, 0.8f, 0.1f, 0.01f), ElementContent.SwipeControl())
        val result = DesignValidator().validate(doc(tiny, reject, tinySwipe))
        val button = result.document.element("a")!!.frame
        assertEquals(DesignValidator.MIN_CONTROL_WIDTH, button.width, 1e-6f)
        assertEquals(DesignValidator.MIN_CONTROL_HEIGHT, button.height, 1e-6f)
        assertEquals(0.5f, button.centerX, 1e-6f)
        val swipe = result.document.element("s")!!.frame
        assertEquals(DesignValidator.MIN_SWIPE_LENGTH_H, swipe.width, 1e-6f)
        assertTrue(IssueType.CONTROL_TOO_SMALL in issues(result))
    }

    @Test
    fun decorationsHaveNoControlMinimum() {
        val small = DesignElement("t", Frame(0.1f, 0.1f, 0.03f, 0.02f), ElementContent.Shape())
        val el = DesignValidator().validate(doc(small, answer, reject)).document.element("t")!!
        assertEquals(0.03f, el.frame.width, 1e-6f)
    }

    @Test
    fun radialSwipeProvidesBothActionsAndEnforcesMinSize() {
        val tinyRadial = DesignElement(
            "rad",
            Frame.centered(0.5f, 0.7f, 0.1f, 0.05f),
            ElementContent.SwipeControl(SwipeOrientation.RADIAL),
        )
        val result = DesignValidator().validate(doc(tinyRadial))
        assertTrue(DesignValidator.canAnswer(result.document.elements))
        assertTrue(DesignValidator.canReject(result.document.elements))
        val frame = result.document.element("rad")!!.frame
        assertEquals(DesignValidator.MIN_SWIPE_SIZE_RADIAL_W, frame.width, 1e-6f)
        assertEquals(DesignValidator.MIN_SWIPE_SIZE_RADIAL_H, frame.height, 1e-6f)
        assertTrue(IssueType.CONTROL_TOO_SMALL in issues(result))
    }
}
