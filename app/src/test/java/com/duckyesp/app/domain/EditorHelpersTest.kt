package com.duckyesp.app.domain

import com.duckyesp.app.domain.editor.EditorSnapshot
import com.duckyesp.app.domain.editor.TextSearch
import com.duckyesp.app.domain.editor.UndoRedoStack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorHelpersTest {
    private fun snap(t: String) = EditorSnapshot(t, t.length, t.length)

    @Test
    fun undoRedoWalksHistory() {
        val s = UndoRedoStack(snap(""))
        s.record(snap("a"), 0)
        s.record(snap("ab"), 2000)
        s.record(snap("abc"), 4000)
        assertTrue(s.canUndo)
        assertEquals("ab", s.undo()!!.text)
        assertEquals("a", s.undo()!!.text)
        assertEquals("", s.undo()!!.text)
        assertFalse(s.canUndo)
        assertNull(s.undo())
        assertEquals("a", s.redo()!!.text)
        assertEquals("ab", s.redo()!!.text)
        s.record(snap("abX"), 9000)
        assertFalse(s.canRedo)
    }

    @Test
    fun rapidTypingIsCoalesced() {
        val s = UndoRedoStack(snap("x"))
        s.record(snap("xa"), 1000)
        s.record(snap("xab"), 1100)
        s.record(snap("xabc"), 1200)
        assertEquals("x", s.undo()!!.text)
        assertFalse(s.canUndo)
    }

    @Test
    fun selectionOnlyChangesAreNotHistory() {
        val s = UndoRedoStack(snap("abc"))
        s.record(EditorSnapshot("abc", 0, 1), 10)
        assertFalse(s.canUndo)
        assertEquals(0, s.value.selectionStart)
    }

    @Test
    fun historyIsBounded() {
        val s = UndoRedoStack(snap(""), limit = 3, coalesceMs = 0)
        for (i in 1..10) s.record(snap("x".repeat(i)), i * 10L)
        var count = 0
        while (s.undo() != null) count++
        assertEquals(3, count)
    }

    @Test
    fun searchFindsNonOverlappingMatchesCaseInsensitively() {
        val text = "ENTER\nenter\nEnTeR"
        val m = TextSearch.findAll(text, "enter")
        assertEquals(3, m.size)
        assertEquals(0..4, m[0])
        assertEquals(1, TextSearch.findAll(text, "enter", ignoreCase = false).size)
        assertEquals(2, TextSearch.findAll("aaaa", "aa").size)
        assertTrue(TextSearch.findAll("abc", "").isEmpty())
    }

    @Test
    fun nextAndPreviousWrapAround() {
        val m = TextSearch.findAll("a b a b a", "a")
        assertEquals(1, TextSearch.nextIndex(m, 1, true))
        assertEquals(0, TextSearch.nextIndex(m, 9, true))
        assertEquals(1, TextSearch.nextIndex(m, 5, false))
        assertEquals(2, TextSearch.nextIndex(m, 0, false))
        assertEquals(-1, TextSearch.nextIndex(emptyList(), 0, true))
    }

    @Test
    fun replace() {
        assertEquals(1, TextSearch.replaceAll("STRING x", "x", "y").second)
        val (out, n) = TextSearch.replaceAll("DELAY 5\nDELAY 5", "DELAY", "REM")
        assertEquals("REM 5\nREM 5", out)
        assertEquals(2, n)
        assertEquals("a-c", TextSearch.replaceRange("abc", 1..1, "-"))
        assertEquals("same" to 0, TextSearch.replaceAll("same", "zzz", "q"))
    }
}
