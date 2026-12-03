package com.ekaai.callcanvas.editor

import com.ekaai.callcanvas.design.Background
import com.ekaai.callcanvas.design.DesignDocument
import com.ekaai.callcanvas.design.DesignElement
import com.ekaai.callcanvas.design.DesignValidator
import java.util.UUID

/**
 * Editing model with undo and redo. Documents are immutable, so history entries are cheap snapshots. Continuous
 * gestures (drag, resize, rotate, slider changes) run inside a transaction and produce one history entry.
 */
@Suppress("TooManyFunctions")
class EditorState(initial: DesignDocument, private val historyLimit: Int = DEFAULT_HISTORY) {
    var document = initial
        private set
    var selectedId: String? = null
        private set
    var savedDocument = initial
        private set

    private val undoStack = ArrayDeque<DesignDocument>()
    private val redoStack = ArrayDeque<DesignDocument>()
    private var transactionStart: DesignDocument? = null
    private var clipboard: DesignElement? = null

    val selected get() = selectedId?.let { document.element(it) }
    val canUndo get() = undoStack.isNotEmpty()
    val canRedo get() = redoStack.isNotEmpty()
    val canPaste get() = clipboard != null
    val isDirty get() = document != savedDocument

    fun markSaved(saved: DesignDocument) {
        document = saved
        savedDocument = saved
    }

    fun select(id: String?) {
        selectedId = id?.takeIf { document.element(it) != null }
    }

    fun commit(newDocument: DesignDocument) {
        if (transactionStart != null) {
            document = newDocument
            return
        }
        if (newDocument == document) return
        pushUndo(document)
        redoStack.clear()
        document = newDocument
    }

    fun beginTransaction() {
        if (transactionStart == null) transactionStart = document
    }

    fun endTransaction() {
        val start = transactionStart ?: return
        transactionStart = null
        if (start != document) {
            pushUndo(start)
            redoStack.clear()
        }
    }

    fun undo(): Boolean {
        endTransaction()
        val previous = undoStack.removeLastOrNull() ?: return false
        redoStack.addLast(document)
        document = previous
        select(selectedId)
        return true
    }

    fun redo(): Boolean {
        endTransaction()
        val next = redoStack.removeLastOrNull() ?: return false
        pushUndo(document)
        document = next
        select(selectedId)
        return true
    }

    private fun pushUndo(doc: DesignDocument) {
        undoStack.addLast(doc)
        while (undoStack.size > historyLimit) undoStack.removeFirst()
    }

    fun add(element: DesignElement) {
        commit(document.copy(elements = document.elements + element))
        selectedId = element.id
    }

    fun update(id: String, transform: (DesignElement) -> DesignElement) {
        val elements = document.elements.map { if (it.id == id) transform(it) else it }
        commit(document.copy(elements = elements))
    }

    fun setBackground(background: Background) = commit(document.copy(background = background))

    fun rename(name: String) = commit(document.copy(name = name.trim().ifEmpty { document.name }))

    /** Call actions can never be removed entirely, and locked elements are protected. */
    fun canDelete(id: String): Boolean {
        val element = document.element(id) ?: return false
        if (element.locked) return false
        if (!element.isCallControl) return true
        val remaining = document.elements.filter { it.id != id }
        return DesignValidator.canAnswer(remaining) && DesignValidator.canReject(remaining)
    }

    fun delete(id: String): Boolean {
        if (!canDelete(id)) return false
        commit(document.copy(elements = document.elements.filter { it.id != id }))
        if (selectedId == id) selectedId = null
        return true
    }

    fun duplicate(id: String): DesignElement? {
        val source = document.element(id) ?: return null
        val copy = source.copy(id = newId(), frame = source.frame.offset(PASTE_OFFSET, PASTE_OFFSET), locked = false)
        val index = document.elements.indexOfFirst { it.id == id }
        val elements = document.elements.toMutableList().apply { add(index + 1, copy) }
        commit(document.copy(elements = elements))
        selectedId = copy.id
        return copy
    }

    fun copy(id: String) {
        clipboard = document.element(id)
    }

    fun paste(): DesignElement? {
        val source = clipboard ?: return null
        val copy = source.copy(id = newId(), frame = source.frame.offset(PASTE_OFFSET, PASTE_OFFSET), locked = false)
        clipboard = copy
        add(copy)
        return copy
    }

    fun moveLayer(id: String, toIndex: Int) {
        val from = document.elements.indexOfFirst { it.id == id }
        if (from < 0) return
        val target = toIndex.coerceIn(0, document.elements.lastIndex)
        if (from == target) return
        val elements = document.elements.toMutableList()
        val element = elements.removeAt(from)
        elements.add(target, element)
        commit(document.copy(elements = elements))
    }

    fun bringForward(id: String) = moveLayer(id, indexOf(id) + 1)
    fun sendBackward(id: String) = moveLayer(id, indexOf(id) - 1)
    fun bringToFront(id: String) = moveLayer(id, document.elements.lastIndex)
    fun sendToBack(id: String) = moveLayer(id, 0)

    fun indexOf(id: String) = document.elements.indexOfFirst { it.id == id }

    fun toggleLock(id: String) = update(id) { it.copy(locked = !it.locked) }

    /** Call controls must stay visible. */
    fun toggleHidden(id: String): Boolean {
        val element = document.element(id) ?: return false
        if (element.isCallControl && !element.hidden) return false
        update(id) { it.copy(hidden = !it.hidden) }
        if (selectedId == id && !element.hidden) selectedId = null
        return true
    }

    companion object {
        const val DEFAULT_HISTORY = 100
        const val PASTE_OFFSET = 0.03f

        fun newId() = UUID.randomUUID().toString()
    }
}
