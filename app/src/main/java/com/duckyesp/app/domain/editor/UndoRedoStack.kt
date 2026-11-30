package com.duckyesp.app.domain.editor

data class EditorSnapshot(val text: String, val selectionStart: Int, val selectionEnd: Int)

class UndoRedoStack(
    initial: EditorSnapshot,
    private val limit: Int = 200,
    private val coalesceMs: Long = 700
) {
    private val undoStack = ArrayDeque<EditorSnapshot>()
    private val redoStack = ArrayDeque<EditorSnapshot>()
    private var current: EditorSnapshot = initial
    private var lastChangeAt: Long = Long.MIN_VALUE / 2

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    val value: EditorSnapshot get() = current

    fun reset(initial: EditorSnapshot) {
        undoStack.clear()
        redoStack.clear()
        current = initial
        lastChangeAt = Long.MIN_VALUE / 2
    }

    fun record(next: EditorSnapshot, nowMs: Long) {
        if (next.text == current.text) {
            current = next
            return
        }
        if (undoStack.isEmpty() || nowMs - lastChangeAt > coalesceMs) {
            undoStack.addLast(current)
            if (undoStack.size > limit) undoStack.removeFirst()
        }
        current = next
        lastChangeAt = nowMs
        redoStack.clear()
    }

    fun undo(): EditorSnapshot? {
        val previous = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(current)
        current = previous
        lastChangeAt = Long.MIN_VALUE / 2
        return previous
    }

    fun redo(): EditorSnapshot? {
        val next = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(current)
        current = next
        lastChangeAt = Long.MIN_VALUE / 2
        return next
    }
}
