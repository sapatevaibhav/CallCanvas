package com.ekaai.callcanvas

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ekaai.callcanvas.design.CallAction
import com.ekaai.callcanvas.design.DesignDocument
import com.ekaai.callcanvas.design.DesignElement
import com.ekaai.callcanvas.design.DesignJson
import com.ekaai.callcanvas.design.DesignValidator
import com.ekaai.callcanvas.design.ElementContent
import com.ekaai.callcanvas.design.Frame
import com.ekaai.callcanvas.design.PresetLibrary
import com.ekaai.callcanvas.render.CallButtonView
import com.ekaai.callcanvas.render.CallScreenView
import com.ekaai.callcanvas.render.DynamicValues
import com.ekaai.callcanvas.render.RenderAssets
import com.ekaai.callcanvas.render.RenderMode
import com.ekaai.callcanvas.render.SwipeControlView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Renders designs exactly as the incoming call screen does and drives the controls with real touch events. */
@RunWith(AndroidJUnit4::class)
class CallScreenRendererTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val width = 1080
    private val height = 2400

    private fun render(
        document: DesignDocument,
        mode: RenderMode = RenderMode.LIVE,
        actions: MutableList<CallAction> = mutableListOf(),
    ): CallScreenView {
        lateinit var view: CallScreenView
        instrumentation.runOnMainSync {
            view = CallScreenView(context)
            view.actionHandler = CallScreenView.actionHandler { actions += it }
            val validated = DesignValidator().validate(document).document
            view.render(validated, DynamicValues.SAMPLE, RenderAssets.EMPTY, mode)
            view.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, width, height)
        }
        return view
    }

    private fun touch(view: View, action: Int, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, action, x, y, 0)
        instrumentation.runOnMainSync { view.dispatchTouchEvent(event) }
        event.recycle()
    }

    private fun swipe(view: View, fromX: Float, fromY: Float, toX: Float, toY: Float, steps: Int = 12) {
        touch(view, MotionEvent.ACTION_DOWN, fromX, fromY)
        for (i in 1..steps) {
            touch(view, MotionEvent.ACTION_MOVE, fromX + (toX - fromX) * i / steps, fromY + (toY - fromY) * i / steps)
        }
        touch(view, MotionEvent.ACTION_UP, toX, toY)
    }

    @Test
    fun everyPresetRendersWithoutErrors() {
        PresetLibrary.all.forEach { preset ->
            val view = render(preset)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            instrumentation.runOnMainSync { view.draw(Canvas(bitmap)) }
            assertTrue(preset.name, view.childCount > preset.elements.size - 1)
            bitmap.recycle()
        }
    }

    @Test
    fun repositionedButtonsMapToTheirActions() {
        // Answer at the top left, reject at the top right: unusual positions must still work.
        val doc = DesignDocument(
            id = "d", name = "D",
            elements = listOf(
                DesignElement("a", Frame(0.05f, 0.05f, 0.2f, 0.09f), ElementContent.CallButton(CallAction.ANSWER)),
                DesignElement("r", Frame(0.75f, 0.05f, 0.2f, 0.09f), ElementContent.CallButton(CallAction.REJECT)),
            ),
        )
        val actions = mutableListOf<CallAction>()
        val view = render(doc, actions = actions)
        val answer = view.viewFor("a") as CallButtonView
        val reject = view.viewFor("r") as CallButtonView
        instrumentation.runOnMainSync { answer.performClick() }
        instrumentation.runOnMainSync { reject.performClick() }
        assertEquals(listOf(CallAction.ANSWER, CallAction.REJECT), actions)
    }

    @Test
    fun decorationOnTopDoesNotBlockControl() {
        val button = DesignElement("a", Frame(0.4f, 0.8f, 0.2f, 0.09f), ElementContent.CallButton(CallAction.ANSWER))
        val cover = DesignElement("cover", Frame(0f, 0.7f, 1f, 0.3f), ElementContent.Shape())
        val reject = DesignElement("r", Frame(0.05f, 0.05f, 0.2f, 0.09f), ElementContent.CallButton(CallAction.REJECT))
        val view = render(DesignDocument("d", "D", elements = listOf(button, cover, reject)))
        val cx = 0.5f * width
        val cy = (0.8f + 0.045f) * height
        // The view is not attached to a window, so the click itself is never posted; the press state shows which
        // view received the touch.
        touch(view, MotionEvent.ACTION_DOWN, cx, cy)
        assertTrue(view.viewFor("a")!!.isPressed)
        assertFalse(view.viewFor("cover")!!.isPressed)
        touch(view, MotionEvent.ACTION_CANCEL, cx, cy)
    }

    @Test
    fun smallControlsGetMinimumTouchTarget() {
        val tiny = DesignElement("a", Frame(0.5f, 0.5f, 0.02f, 0.01f), ElementContent.CallButton(CallAction.ANSWER))
        val view = render(DesignDocument("d", "D", elements = listOf(tiny)))
        val minPx = context.resources.getDimensionPixelSize(org.fossify.phone.R.dimen.cc_min_touch_target)
        val button = view.viewFor("a")!!
        assertTrue(button.width >= minPx && button.height >= minPx)
    }

    @Test
    fun editorModeControlsDoNothing() {
        val actions = mutableListOf<CallAction>()
        val view = render(PresetLibrary.get(PresetLibrary.CLASSIC)!!, RenderMode.EDITOR, actions)
        val answer = view.viewFor("answer") as CallButtonView
        assertFalse(answer.isClickable)
        swipe(
            view,
            answer.left + answer.width / 2f,
            answer.top + answer.height / 2f,
            answer.left + answer.width / 2f,
            answer.top + answer.height / 2f + 1,
        )
        assertTrue(actions.isEmpty())
    }

    @Test
    fun horizontalSwipeAnswersAndRejects() {
        val preset = PresetLibrary.get(PresetLibrary.SLIDE)!!
        listOf(1f to CallAction.ANSWER, -1f to CallAction.REJECT).forEach { (direction, expected) ->
            val actions = mutableListOf<CallAction>()
            val view = render(preset, actions = actions)
            val control = view.viewFor("swipe") as SwipeControlView
            val cx = control.left + control.width / 2f
            val cy = control.top + control.height / 2f
            swipe(view, cx, cy, cx + direction * control.width / 2f, cy)
            assertEquals(listOf(expected), actions)
        }
    }

    @Test
    fun verticalSwipeUpAnswersDownRejects() {
        val preset = PresetLibrary.get(PresetLibrary.RISE)!!
        listOf(-1f to CallAction.ANSWER, 1f to CallAction.REJECT).forEach { (direction, expected) ->
            val actions = mutableListOf<CallAction>()
            val view = render(preset, actions = actions)
            val control = view.viewFor("swipe")!!
            val cx = control.left + control.width / 2f
            val cy = control.top + control.height / 2f
            swipe(view, cx, cy, cx, cy + direction * control.height / 2f)
            assertEquals(listOf(expected), actions)
        }
    }

    @Test
    fun radialSwipeTopRightAnswersDownLeftRejects() {
        val preset = PresetLibrary.get(PresetLibrary.ORBIT)!!
        val cases = listOf(
            Triple(0f, -1f, CallAction.ANSWER),
            Triple(1f, 0f, CallAction.ANSWER),
            Triple(0f, 1f, CallAction.REJECT),
            Triple(-1f, 0f, CallAction.REJECT),
        )
        cases.forEach { (dx, dy, expected) ->
            val actions = mutableListOf<CallAction>()
            val view = render(preset, actions = actions)
            val control = view.viewFor("swipe")!!
            val cx = control.left + control.width / 2f
            val cy = control.top + control.height / 2f
            val r = minOf(control.width, control.height) / 2f
            swipe(view, cx, cy, cx + dx * r, cy + dy * r)
            assertEquals(listOf(expected), actions)
        }
    }

    @Test
    fun oldPresetLeftAnswersRightRejects() {
        val preset = PresetLibrary.get(PresetLibrary.OLD)!!
        listOf(-1f to CallAction.ANSWER, 1f to CallAction.REJECT).forEach { (direction, expected) ->
            val actions = mutableListOf<CallAction>()
            val view = render(preset, actions = actions)
            val control = view.viewFor("swipe") as SwipeControlView
            val cx = control.left + control.width / 2f
            val cy = control.top + control.height / 2f
            swipe(view, cx, cy, cx + direction * control.width / 2f, cy)
            assertEquals(listOf(expected), actions)
        }
    }

    @Test
    fun incompleteAndOffHandleSwipesDoNothing() {
        val actions = mutableListOf<CallAction>()
        val view = render(PresetLibrary.get(PresetLibrary.SLIDE)!!, actions = actions)
        val control = view.viewFor("swipe")!!
        val cx = control.left + control.width / 2f
        val cy = control.top + control.height / 2f
        swipe(view, cx, cy, cx + control.width * 0.2f, cy)
        swipe(view, control.left + 10f, cy, control.right - 10f, cy)
        touch(view, MotionEvent.ACTION_DOWN, cx, cy)
        touch(view, MotionEvent.ACTION_MOVE, cx + control.width * 0.45f, cy)
        touch(view, MotionEvent.ACTION_CANCEL, cx + control.width * 0.45f, cy)
        assertTrue(actions.isEmpty())
    }

    @Test
    fun swipeTriggersOnlyOnce() {
        val actions = mutableListOf<CallAction>()
        val view = render(PresetLibrary.get(PresetLibrary.SLIDE)!!, actions = actions)
        val control = view.viewFor("swipe")!!
        val cx = control.left + control.width / 2f
        val cy = control.top + control.height / 2f
        swipe(view, cx, cy, control.right.toFloat(), cy)
        swipe(view, cx, cy, control.left.toFloat(), cy)
        assertEquals(listOf(CallAction.ANSWER), actions)
    }

    @Test
    fun invalidDesignFallsBackToRenderableDocument() {
        val broken = DesignJson.default.decodeOrNull(
            """
            {"id":"x","name":"N","elements":[{"id":"e","frame":{"x":"NaN","y":0,"width":0,"height":0},
            "content":{"type":"text","text":"hi"}}]}
            """.trimIndent(),
        )
        val doc = broken ?: DesignDocument("x", "N")
        val view = render(doc)
        // The validator adds answer and reject controls so the call can always be handled.
        val controls = (0 until view.childCount).map { view.getChildAt(it) }.filterIsInstance<CallButtonView>()
        assertEquals(setOf(CallAction.ANSWER, CallAction.REJECT), controls.map { it.action }.toSet())
    }

    @Test
    fun missingAssetsAreDroppedForLiveRendering() {
        val image = DesignElement("img", Frame(0f, 0f, 0.5f, 0.2f), ElementContent.Image("missing"))
        val validated = DesignValidator { false }.validate(DesignDocument("d", "D", elements = listOf(image)))
        assertTrue(validated.hasMissingAssets)
        val view = render(validated.document)
        assertEquals(null, view.viewFor("img"))
        assertNotNull(view)
    }

    @Test
    fun initialRenderIsWithinBudget() {
        val preset = PresetLibrary.get(PresetLibrary.STACK)!!
        render(preset) // warm up class loading and fonts
        val start = SystemClock.elapsedRealtime()
        render(preset)
        val elapsed = SystemClock.elapsedRealtime() - start
        assertTrue("render took $elapsed ms", elapsed < 300)
    }
}
