package com.ekaai.callcanvas.render

import com.ekaai.callcanvas.design.CallAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SwipeTrackerTest {
    private fun tracker(answerAtEnd: Boolean = true) =
        SwipeTracker(
            travel = 300f,
            handleRadius = 40f,
            maxCrossDrift = 120f,
            threshold = 0.75f,
            answerAtEnd = answerAtEnd,
        )

    private fun SwipeTracker.drag(to: Float, cross: Float = 0f): CallAction? {
        assertTrue(down(0f, 0f))
        var x = 0f
        while (x != to) {
            x = if (to > 0) minOf(x + 20f, to) else maxOf(x - 20f, to)
            move(x, cross)
        }
        return up()
    }

    @Test
    fun fullSwipeTowardsEndAnswers() = assertEquals(CallAction.ANSWER, tracker().drag(300f))

    @Test
    fun fullSwipeTowardsStartRejects() = assertEquals(CallAction.REJECT, tracker().drag(-300f))

    @Test
    fun directionsCanBeSwapped() {
        assertEquals(CallAction.REJECT, tracker(answerAtEnd = false).drag(300f))
        assertEquals(CallAction.ANSWER, tracker(answerAtEnd = false).drag(-300f))
    }

    @Test
    fun incompleteSwipeSpringsBack() {
        val t = tracker()
        assertNull(t.drag(200f)) // 0.67 < threshold
        assertEquals(0f, t.progress, 0f)
    }

    @Test
    fun thresholdIsInclusive() = assertEquals(CallAction.ANSWER, tracker().drag(225f))

    @Test
    fun touchOutsideHandleIsIgnored() {
        val t = tracker()
        assertFalse(t.down(150f, 0f))
        t.move(300f, 0f)
        assertNull(t.up())
        assertFalse(t.down(0f, 60f))
    }

    @Test
    fun cancelEventResets() {
        val t = tracker()
        t.down(0f, 0f)
        t.move(290f, 0f)
        t.cancel()
        assertNull(t.up())
        assertEquals(0f, t.progress, 0f)
    }

    @Test
    fun driftingOffTheTrackCancels() {
        val t = tracker()
        t.down(0f, 0f)
        t.move(150f, 10f)
        t.move(300f, 200f)
        assertFalse(t.isDragging)
        assertNull(t.up())
    }

    @Test
    fun goingBackBeforeReleaseDoesNotTrigger() {
        val t = tracker()
        t.down(0f, 0f)
        t.move(300f, 0f)
        t.move(20f, 0f)
        assertNull(t.up())
    }

    @Test
    fun progressIsRelativeToTouchDownAndClamped() {
        val t = tracker()
        t.down(30f, 0f)
        t.move(130f, 0f)
        assertEquals(100f / 300f, t.progress, 1e-4f)
        t.move(2000f, 0f)
        assertEquals(1f, t.progress, 0f)
    }

    @Test
    fun accidentalTapDoesNothing() {
        val t = tracker()
        t.down(5f, 5f)
        t.move(8f, 4f)
        assertNull(t.up())
    }
}

class RadialSwipeTrackerTest {
    private fun tracker(answerAtEnd: Boolean = true) =
        RadialSwipeTracker(
            travel = 300f,
            handleRadius = 60f,
            threshold = 0.75f,
            answerAtEnd = answerAtEnd,
        )

    private fun RadialSwipeTracker.drag(toX: Float, toY: Float): CallAction? {
        assertTrue(down(0f, 0f))
        val steps = 15
        for (i in 1..steps) {
            move(toX * i / steps, toY * i / steps)
        }
        return up()
    }

    @Test
    fun topAndRightSwipesAnswer() {
        assertEquals(CallAction.ANSWER, tracker().drag(0f, 300f))
        assertEquals(CallAction.ANSWER, tracker().drag(300f, 0f))
        assertEquals(CallAction.ANSWER, tracker().drag(220f, 220f))
    }

    @Test
    fun downAndLeftSwipesReject() {
        assertEquals(CallAction.REJECT, tracker().drag(0f, -300f))
        assertEquals(CallAction.REJECT, tracker().drag(-300f, 0f))
        assertEquals(CallAction.REJECT, tracker().drag(-220f, -220f))
    }

    @Test
    fun directionsCanBeSwapped() {
        assertEquals(CallAction.REJECT, tracker(answerAtEnd = false).drag(0f, 300f))
        assertEquals(CallAction.REJECT, tracker(answerAtEnd = false).drag(300f, 0f))
        assertEquals(CallAction.ANSWER, tracker(answerAtEnd = false).drag(0f, -300f))
        assertEquals(CallAction.ANSWER, tracker(answerAtEnd = false).drag(-300f, 0f))
    }

    @Test
    fun incompleteSwipeSpringsBack() {
        val t = tracker()
        assertNull(t.drag(0f, 200f))
        assertEquals(0f, t.progress, 0f)
        assertEquals(0f, t.offsetX, 0f)
        assertEquals(0f, t.offsetY, 0f)
    }

    @Test
    fun thresholdIsInclusive() = assertEquals(CallAction.ANSWER, tracker().drag(0f, 225f))

    @Test
    fun touchOutsideHandleIsIgnored() {
        val t = tracker()
        assertFalse(t.down(120f, 0f))
        t.move(300f, 0f)
        assertNull(t.up())
    }

    @Test
    fun cancelResetsOffsets() {
        val t = tracker()
        t.down(0f, 0f)
        t.move(280f, 20f)
        t.cancel()
        assertNull(t.up())
        assertEquals(0f, t.progress, 0f)
    }

    @Test
    fun neutralAntiDiagonalDoesNotTrigger() {
        assertNull(tracker().drag(-250f, 250f))
        assertNull(tracker().drag(250f, -250f))
    }
}
