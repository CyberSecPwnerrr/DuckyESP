package com.duckyesp.app.domain

import com.duckyesp.app.domain.layout.HidModifiers
import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.script.ScriptCommand
import com.duckyesp.app.domain.script.ScriptErrorCode
import com.duckyesp.app.domain.script.ScriptParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptParserTest {
    private fun parse(text: String, layout: KeyboardLayout = KeyboardLayout.EN) = ScriptParser.parse(text, layout)

    private fun firstCode(text: String, layout: KeyboardLayout = KeyboardLayout.EN): ScriptErrorCode? =
        parse(text, layout).issues.firstOrNull()?.code

    @Test
    fun splitLinesMatchesFirmwareRules() {
        assertEquals(0, ScriptParser.splitLines("").size)
        assertEquals(listOf("a"), ScriptParser.splitLines("a\n"))
        assertEquals(listOf("a", "", "b"), ScriptParser.splitLines("a\n\nb"))
        assertEquals(listOf(""), ScriptParser.splitLines("\n"))
        assertEquals(listOf("a", "b"), ScriptParser.splitLines("a\r\nb\r\n"))
    }

    @Test
    fun parsesAllCommandKinds() {
        val script = parse("REM hi\nSTRING Hello\nSTRINGLN done\nDELAY 250\nENTER\nCTRL c\nGUI\nREPEAT 3\n")
        assertTrue(script.isValid)
        assertEquals(8, script.lineCount)
        assertEquals(ScriptCommand.Nop, script.lines[0].command)
        assertEquals(ScriptCommand.Text("Hello", false), script.lines[1].command)
        assertEquals(ScriptCommand.Text("done", true), script.lines[2].command)
        assertEquals(ScriptCommand.Delay(250), script.lines[3].command)
        assertEquals(ScriptCommand.Key(0, 0x28, true), script.lines[4].command)
        assertEquals(ScriptCommand.Key(HidModifiers.LEFT_CTRL, 0x06, true), script.lines[5].command)
        assertEquals(ScriptCommand.Key(HidModifiers.LEFT_GUI, 0, false), script.lines[6].command)
        assertEquals(ScriptCommand.Repeat(3), script.lines[7].command)
        assertEquals(7, script.executableCount)
    }

    @Test
    fun stringKeepsLeadingAndTrailingSpacesAfterSingleSeparator() {
        val cmd = parse("STRING  two  ").lines[0].command as ScriptCommand.Text
        assertEquals(" two  ", cmd.text)
    }

    @Test
    fun unknownCommandHasUsefulMessage() {
        val script = parse("STRNG hello\nstring hi\nFOO")
        assertFalse(script.isValid)
        assertEquals(3, script.issues.size)
        assertEquals(ScriptErrorCode.UNKNOWN_COMMAND, script.issues[0].code)
        assertTrue(script.issues[0].message.contains("STRING"))
        assertTrue(script.issues[1].message.contains("Did you mean STRING"))
        assertEquals(1, script.issues[0].line)
        assertEquals(3, script.issues[2].line)
    }

    @Test
    fun argumentValidation() {
        assertEquals(ScriptErrorCode.MISSING_ARGUMENT, firstCode("STRING"))
        assertEquals(ScriptErrorCode.MISSING_ARGUMENT, firstCode("DELAY"))
        assertEquals(ScriptErrorCode.INVALID_ARGUMENT, firstCode("DELAY abc"))
        assertEquals(ScriptErrorCode.VALUE_OUT_OF_RANGE, firstCode("DELAY 0"))
        assertEquals(ScriptErrorCode.VALUE_OUT_OF_RANGE, firstCode("DELAY 600001"))
        assertEquals(ScriptErrorCode.VALUE_OUT_OF_RANGE, firstCode("DELAY 99999999999"))
        assertEquals(ScriptErrorCode.UNEXPECTED_ARGUMENT, firstCode("ENTER now"))
        assertEquals(ScriptErrorCode.INVALID_KEY_COMBINATION, firstCode("CTRL abc"))
        assertEquals(ScriptErrorCode.UNKNOWN_COMMAND, firstCode("CTRL-CTRL c"))
        assertNotNull(parse("STRINGLN").lines[0].command)
        assertTrue(parse("STRINGLN").isValid)
    }

    @Test
    fun repeatRules() {
        assertEquals(ScriptErrorCode.REPEAT_WITHOUT_TARGET, firstCode("REPEAT 2"))
        assertEquals(ScriptErrorCode.REPEAT_WITHOUT_TARGET, firstCode("REM x\nREPEAT 2"))
        assertEquals(ScriptErrorCode.REPEAT_WITHOUT_TARGET, firstCode("ENTER\nREPEAT 2\nREPEAT 2"))
        assertEquals(ScriptErrorCode.VALUE_OUT_OF_RANGE, firstCode("ENTER\nREPEAT 1001"))
        assertTrue(parse("ENTER\nREM gap\n\nREPEAT 5").isValid)
    }

    @Test
    fun modifierCombinations() {
        val ctrlAlt = parse("CTRL-ALT DELETE").lines[0].command as ScriptCommand.Key
        assertEquals(HidModifiers.LEFT_CTRL or HidModifiers.LEFT_ALT, ctrlAlt.modifiers)
        assertEquals(0x4C, ctrlAlt.usage)
        val upper = parse("CTRL C").lines[0].command as ScriptCommand.Key
        assertEquals(0x06, upper.usage)
        val de = parse("CTRL z", KeyboardLayout.DE).lines[0].command as ScriptCommand.Key
        assertEquals(0x1C, de.usage)
        val altf4 = parse("ALT F4").lines[0].command as ScriptCommand.Key
        assertEquals(0x3D, altf4.usage)
        assertTrue(parse("SHIFT-GUI s").isValid)
        assertTrue(parse("WINDOWS r").isValid)
    }

    @Test
    fun layoutDependentValidation() {
        assertEquals(ScriptErrorCode.UNMAPPABLE_CHARACTER, firstCode("STRING grüße", KeyboardLayout.EN))
        assertTrue(parse("STRING grüße", KeyboardLayout.DE).isValid)
        assertEquals(ScriptErrorCode.UNMAPPABLE_CHARACTER, firstCode("STRING €", KeyboardLayout.EN))
        assertTrue(parse("STRING €@|\\{}", KeyboardLayout.DE).isValid)
    }

    @Test
    fun limits() {
        val longLine = "STRING " + "a".repeat(600)
        assertEquals(ScriptErrorCode.LINE_TOO_LONG, firstCode(longLine))
        val tooMany = "ENTER\n".repeat(4001)
        assertTrue(parse(tooMany).issues.any { it.code == ScriptErrorCode.TOO_MANY_LINES })
        val huge = "STRING " + "a".repeat(400) + "\n"
        assertTrue(parse(huge.repeat(100)).issues.any { it.code == ScriptErrorCode.SCRIPT_TOO_LARGE })
    }

    @Test
    fun errorsDoNotPoisonLaterLines() {
        val script = parse("BAD\nENTER\nBAD2")
        assertEquals(setOf(1, 3), script.errorLines)
    }

    @Test
    fun durationEstimate() {
        val script = parse("DELAY 100\nSTRING abc\nENTER\nREPEAT 2")
        assertEquals(100L + 30 + 10 + 20, ScriptParser.estimateDurationMs(script, 10))
    }
}
