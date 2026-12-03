package com.ekaai.callcanvas.editor

import com.ekaai.callcanvas.design.Background
import com.ekaai.callcanvas.design.CallAction
import com.ekaai.callcanvas.design.DesignDocument
import com.ekaai.callcanvas.design.DesignElement
import com.ekaai.callcanvas.design.ElementContent
import com.ekaai.callcanvas.design.Frame
import com.ekaai.callcanvas.design.ShapeKind
import com.ekaai.callcanvas.design.SwipeOrientation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorStateTest {
    private val factory = ElementFactory(9f / 19.5f)
    private val answer = DesignElement("a", Frame(0.6f, 0.8f, 0.2f, 0.1f), ElementContent.CallButton(CallAction.ANSWER))
    private val reject = DesignElement("r", Frame(0.2f, 0.8f, 0.2f, 0.1f), ElementContent.CallButton(CallAction.REJECT))
    private fun state() = EditorState(DesignDocument(id = "d", name = "D", elements = listOf(answer, reject)))

    @Test
    fun addSelectsAndUndoRedoWork() {
        val s = state()
        val text = factory.text("Hi")
        s.add(text)
        assertEquals(text.id, s.selectedId)
        assertEquals(3, s.document.elements.size)
        assertTrue(s.undo())
        assertEquals(2, s.document.elements.size)
        assertTrue(s.redo())
        assertEquals(text, s.document.elements.last())
        assertFalse(s.redo())
    }

    @Test
    fun newEditClearsRedo() {
        val s = state()
        s.add(factory.text("1"))
        s.undo()
        s.add(factory.text("2"))
        assertFalse(s.canRedo)
    }

    @Test
    fun dragTransactionIsOneUndoStep() {
        val s = state()
        s.beginTransaction()
        repeat(20) { i -> s.update("a") { it.copy(frame = it.frame.offset(0.01f * i, 0f)) } }
        s.endTransaction()
        val moved = s.document.element("a")!!.frame
        assertNotEquals(answer.frame, moved)
        s.undo()
        assertEquals(answer.frame, s.document.element("a")!!.frame)
        assertFalse(s.canUndo)
    }

    @Test
    fun emptyTransactionAddsNoHistory() {
        val s = state()
        s.beginTransaction()
        s.endTransaction()
        assertFalse(s.canUndo)
    }

    @Test
    fun lastAnswerOrRejectCannotBeDeleted() {
        val s = state()
        assertFalse(s.delete("a"))
        assertFalse(s.delete("r"))
        s.add(factory.button(CallAction.ANSWER))
        assertTrue(s.delete("a"))
    }

    @Test
    fun swipeCountsAsBothActions() {
        val s = state()
        s.add(factory.swipe(SwipeOrientation.HORIZONTAL))
        assertTrue(s.delete("a"))
        assertTrue(s.delete("r"))
        val swipeId = s.document.elements.single().id
        assertFalse(s.delete(swipeId))
    }

    @Test
    fun lockedElementsAreProtected() {
        val s = state()
        val shape = factory.shape(ShapeKind.OVAL)
        s.add(shape)
        s.toggleLock(shape.id)
        assertFalse(s.delete(shape.id))
        s.toggleLock(shape.id)
        assertTrue(s.delete(shape.id))
    }

    @Test
    fun controlsCannotBeHidden() {
        val s = state()
        assertFalse(s.toggleHidden("a"))
        val shape = factory.shape(ShapeKind.RECT)
        s.add(shape)
        assertTrue(s.toggleHidden(shape.id))
        assertTrue(s.document.element(shape.id)!!.hidden)
    }

    @Test
    fun duplicateInsertsAboveWithNewIdAndOffset() {
        val s = state()
        val copy = s.duplicate("a")!!
        assertNotEquals("a", copy.id)
        assertEquals(1, s.indexOf(copy.id) - s.indexOf("a"))
        assertEquals(answer.frame.x + EditorState.PASTE_OFFSET, copy.frame.x, 1e-6f)
    }

    @Test
    fun copyPasteCreatesIndependentCopies() {
        val s = state()
        assertFalse(s.canPaste)
        s.copy("r")
        val first = s.paste()!!
        val second = s.paste()!!
        assertNotEquals(first.id, second.id)
        assertEquals(4, s.document.elements.size)
        assertEquals(second.id, s.selectedId)
    }

    @Test
    fun layerOrdering() {
        val s = state()
        val shape = factory.shape(ShapeKind.RECT)
        s.add(shape)
        s.sendToBack(shape.id)
        assertEquals(0, s.indexOf(shape.id))
        s.bringForward(shape.id)
        assertEquals(1, s.indexOf(shape.id))
        s.bringToFront(shape.id)
        assertEquals(2, s.indexOf(shape.id))
        s.sendBackward(shape.id)
        assertEquals(1, s.indexOf(shape.id))
        s.moveLayer(shape.id, 99)
        assertEquals(2, s.indexOf(shape.id))
    }

    @Test
    fun backgroundAndRenameAreUndoable() {
        val s = state()
        s.setBackground(Background.Solid(5))
        s.rename("  New  ")
        assertEquals("New", s.document.name)
        s.rename("   ")
        assertEquals("New", s.document.name)
        s.undo()
        assertEquals("D", s.document.name)
        s.undo()
        assertEquals(Background.Solid(), s.document.background)
    }

    @Test
    fun historyIsBounded() {
        val s = EditorState(DesignDocument(id = "d", name = "D", elements = listOf(answer, reject)), historyLimit = 3)
        repeat(10) { s.add(factory.text("$it")) }
        var undos = 0
        while (s.undo()) undos++
        assertEquals(3, undos)
    }

    @Test
    fun dirtyTracking() {
        val s = state()
        assertFalse(s.isDirty)
        s.add(factory.text("x"))
        assertTrue(s.isDirty)
        s.markSaved(s.document)
        assertFalse(s.isDirty)
    }

    @Test
    fun drawingStrokesAreEditableAndUndoable() {
        val s = state()
        val drawing = factory.drawing()
        s.add(drawing)
        val stroke = com.ekaai.callcanvas.design.Stroke(listOf(0.1f, 0.1f, 0.5f, 0.5f))
        s.update(drawing.id) { el ->
            el.copy(content = (el.content as ElementContent.Drawing).copy(strokes = listOf(stroke)))
        }
        assertEquals(1, (s.document.element(drawing.id)!!.content as ElementContent.Drawing).strokes.size)
        s.undo()
        assertEquals(0, (s.document.element(drawing.id)!!.content as ElementContent.Drawing).strokes.size)
    }

    @Test
    fun newImageKeepsItsAspectRatioOnCanvas() {
        val canvasAspect = 9f / 19.5f
        val image = ElementFactory(canvasAspect).image("asset", aspect = 2f)
        val pxW = image.frame.width * 900f
        val pxH = image.frame.height * 1950f
        assertEquals(2f, pxW / pxH, 0.01f)
    }
}
