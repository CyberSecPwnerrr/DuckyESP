package com.duckyesp.app.domain

import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.script.ScriptDocument
import com.duckyesp.app.domain.script.ScriptFileException
import com.duckyesp.app.domain.script.ScriptFileFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ScriptFileTest {
    @Test
    fun roundTripPreservesMetadataAndContent() {
        val doc = ScriptDocument("Open Notepad", KeyboardLayout.DE, 25, "GUI r\nDELAY 300\nSTRINGLN notepad\n")
        val text = ScriptFileFormat.encode(doc)
        assertTrue(text.startsWith("#DUCKYESP\nversion: 1\nname: Open Notepad\nlayout: DE\ntypingDelay: 25\n---\n"))
        assertEquals(doc, ScriptFileFormat.decode(text, "ignored"))
    }

    @Test
    fun roundTripWithEmptyContentAndWindowsNewlines() {
        val empty = ScriptDocument("Empty", KeyboardLayout.EN, 0, "")
        assertEquals(empty, ScriptFileFormat.decode(ScriptFileFormat.encode(empty), "x"))
        val crlf = ScriptFileFormat.encode(ScriptDocument("W", KeyboardLayout.EN, 5, "ENTER\n")).replace("\n", "\r\n")
        val decoded = ScriptFileFormat.decode(crlf, "x")
        assertEquals("W", decoded.name)
        assertEquals(5, decoded.typingDelayMs)
    }

    @Test
    fun plainTextImportUsesFallbackMetadata() {
        val doc = ScriptFileFormat.decode("STRING hi\nENTER\n", "payload", KeyboardLayout.DE, 40)
        assertEquals("payload", doc.name)
        assertEquals(KeyboardLayout.DE, doc.layout)
        assertEquals(40, doc.typingDelayMs)
        assertEquals("STRING hi\nENTER\n", doc.content)
        assertFalse(ScriptFileFormat.looksLikeDuckyEsp("STRING hi"))
    }

    @Test
    fun newlinesInNamesAreSanitised() {
        val text = ScriptFileFormat.encode(ScriptDocument("a\nb", KeyboardLayout.EN, 10, "ENTER"))
        assertEquals("a b", ScriptFileFormat.decode(text, "x").name)
    }

    @Test
    fun rejectsInvalidFiles() {
        fun expectFail(text: String) {
            try {
                ScriptFileFormat.decode(text, "x")
                fail("expected ScriptFileException for: $text")
            } catch (_: ScriptFileException) {
            }
        }
        expectFail("#DUCKYESP\nversion: 1\nname: a\n")
        expectFail("#DUCKYESP\nversion: 9\n---\nENTER")
        expectFail("#DUCKYESP\nversion: 1\nlayout: XX\n---\nENTER")
        expectFail("#DUCKYESP\nversion: 1\ntypingDelay: 5000\n---\nENTER")
        expectFail("#DUCKYESP\nversion: 1\ntypingDelay: abc\n---\nENTER")
        expectFail("#DUCKYESP\nversion: one\n---\nENTER")
        expectFail("#DUCKYESP\ngarbage\n---\nENTER")
        expectFail("#DUCKYESP")
    }

    @Test
    fun fileNamesAreSafe() {
        assertEquals("My_script.duckyesp", ScriptFileFormat.fileNameFor("My script"))
        assertEquals("a_b_c.duckyesp", ScriptFileFormat.fileNameFor("a/b\\c"))
        assertEquals("script.duckyesp", ScriptFileFormat.fileNameFor("   "))
        assertEquals("payload", ScriptFileFormat.baseName("payload.txt"))
        assertEquals("noext", ScriptFileFormat.baseName("noext"))
    }
}
