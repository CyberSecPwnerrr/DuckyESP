package com.duckyesp.app.domain

import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.script.ExpressionResult
import com.duckyesp.app.domain.script.ScriptCommand
import com.duckyesp.app.domain.script.ScriptErrorCode
import com.duckyesp.app.domain.script.ScriptExpression
import com.duckyesp.app.domain.script.ScriptParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptControlFlowTest {
    private fun value(text: String, vars: Map<String, Int>? = null, runtime: Boolean = true): Int? =
        (ScriptExpression.evaluate(text, vars, runtime) as? ExpressionResult.Value)?.value

    private fun failure(text: String, vars: Map<String, Int>? = null, runtime: Boolean = true): ScriptErrorCode? =
        (ScriptExpression.evaluate(text, vars, runtime) as? ExpressionResult.Failure)?.code

    private fun issues(script: String) = ScriptParser.parse(script, KeyboardLayout.EN).issues

    private fun codes(script: String) = issues(script).map { it.line to it.code }

    @Test
    fun arithmeticAndPrecedence() {
        assertEquals(7, value("1 + 2 * 3"))
        assertEquals(9, value("(1 + 2) * 3"))
        assertEquals(3, value("10 / 3"))
        assertEquals(1, value("10 % 3"))
        assertEquals(-3, value("-5 + 2"))
        assertEquals(7, value("5 - -2"))
    }

    @Test
    fun comparisonsAndLogic() {
        assertEquals(1, value("3 > 2"))
        assertEquals(0, value("3 <= 2"))
        assertEquals(1, value("2 == 2 && 3 != 4"))
        assertEquals(0, value("0 || 0"))
        assertEquals(1, value("!0"))
        assertEquals(1, value("TRUE && !FALSE"))
    }

    @Test
    fun runtimeErrors() {
        assertEquals(ScriptErrorCode.VALUE_OUT_OF_RANGE, failure("2147483648"))
        assertEquals(ScriptErrorCode.VALUE_OUT_OF_RANGE, failure("2147483647 + 1"))
        assertEquals(ScriptErrorCode.DIVISION_BY_ZERO, failure("1 / 0"))
        assertEquals(ScriptErrorCode.DIVISION_BY_ZERO, failure("1 % 0"))
        assertEquals(0, value("1 / 0", runtime = false))
        assertEquals(0, value("0 && 1 / 0"))
        assertEquals(1, value("1 || 1 / 0"))
    }

    @Test
    fun syntaxErrors() {
        assertEquals(ScriptErrorCode.MISSING_ARGUMENT, failure(""))
        assertEquals(ScriptErrorCode.INVALID_EXPRESSION, failure("1 +"))
        assertEquals(ScriptErrorCode.INVALID_EXPRESSION, failure("(1"))
        assertEquals(ScriptErrorCode.INVALID_EXPRESSION, failure("1)"))
        assertEquals(ScriptErrorCode.INVALID_EXPRESSION, failure("1 = 1"))
        assertEquals(ScriptErrorCode.INVALID_EXPRESSION, failure("5abc"))
        assertEquals(ScriptErrorCode.INVALID_EXPRESSION, failure("foo"))
        assertEquals(ScriptErrorCode.INVALID_EXPRESSION, failure("\$"))
        assertEquals(ScriptErrorCode.INVALID_EXPRESSION, failure("((((((((1))))))))"))
        assertEquals(1, value("((((((1))))))"))
    }

    @Test
    fun variables() {
        val vars = mapOf("a" to 4, "count_2" to 10)
        assertEquals(40, value("\$a * \$count_2", vars))
        assertEquals(1, value("\$a<5&&\$count_2>=10", vars))
        assertEquals(ScriptErrorCode.UNDEFINED_VARIABLE, failure("\$missing", vars))
        assertEquals(1, value("\$anything + 1", null, false))
    }

    @Test
    fun validLoopAndBranches() {
        assertTrue(issues("VAR \$i = 0\nWHILE \$i < 3\nSTRING a\n\$i = \$i + 1\nEND_WHILE\n").isEmpty())
        assertTrue(issues("VAR \$i = 1\nIF \$i == 1 THEN\nSTRING a\nELSE IF \$i == 2 THEN\nSTRING b\nELSE\nSTRING c\nEND_IF\n").isEmpty())
        assertTrue(issues("IF 1 THEN\nWHILE 0\nIF 1 THEN\nSTRING a\nEND_IF\nEND_WHILE\nEND_IF\n").isEmpty())
        assertTrue(issues("REM_BLOCK\nIF 1 THEN\nEND_REM\nSTRING a\n").isEmpty())
    }

    @Test
    fun blockErrors() {
        assertEquals(listOf(1 to ScriptErrorCode.UNMATCHED_BLOCK), codes("END_IF\n"))
        assertEquals(listOf(1 to ScriptErrorCode.UNMATCHED_BLOCK), codes("IF 1 THEN\nSTRING a\n"))
        assertEquals(listOf(3 to ScriptErrorCode.UNMATCHED_BLOCK), codes("IF 1 THEN\nELSE\nELSE\nEND_IF\n"))
        assertEquals(listOf(3 to ScriptErrorCode.UNMATCHED_BLOCK), codes("IF 1 THEN\nELSE\nELSE IF 1 THEN\nEND_IF\n"))
        assertEquals(listOf(2 to ScriptErrorCode.UNMATCHED_BLOCK), codes("WHILE 1\nEND_IF\nEND_WHILE\n"))
        assertEquals(listOf(4 to ScriptErrorCode.UNMATCHED_BLOCK), codes("IF 1 THEN\nSTRING a\nEND_IF\nEND_IF\n"))
    }

    @Test
    fun conditionErrors() {
        assertEquals(listOf(1 to ScriptErrorCode.INVALID_ARGUMENT), codes("IF 1\nEND_IF\n"))
        assertEquals(listOf(1 to ScriptErrorCode.MISSING_ARGUMENT), codes("IF THEN\nEND_IF\n"))
        assertEquals(listOf(1 to ScriptErrorCode.UNDEFINED_VARIABLE), codes("IF \$nope == 1 THEN\nEND_IF\n"))
        assertEquals(listOf(1 to ScriptErrorCode.UNDEFINED_VARIABLE), codes("VAR \$a = \$a + 1\n"))
        assertEquals(listOf(1 to ScriptErrorCode.UNDEFINED_VARIABLE), codes("\$a = 1\n"))
        assertEquals(listOf(1 to ScriptErrorCode.UNEXPECTED_ARGUMENT), codes("ELSE now\n"))
        assertTrue(issues("IF (1 > 0)THEN\nEND_IF\n").isEmpty())
    }

    @Test
    fun repeatRules() {
        assertEquals(listOf(4 to ScriptErrorCode.REPEAT_WITHOUT_TARGET), codes("STRING a\nREPEAT 2\nIF 1 THEN\nREPEAT 2\nEND_IF\n"))
        assertEquals(listOf(3 to ScriptErrorCode.REPEAT_WITHOUT_TARGET), codes("IF 1 THEN\nEND_IF\nREPEAT 2\n"))
        assertEquals(listOf(2 to ScriptErrorCode.REPEAT_WITHOUT_TARGET), codes("VAR \$a = 1\nREPEAT 2\n"))
        assertTrue(issues("VAR \$n = 3\nSTRING a\nREPEAT \$n\nDELAY (5 + 5)\n").isEmpty())
    }

    @Test
    fun depthAndVariableLimits() {
        val deep = "IF 1 THEN\n".repeat(9) + "END_IF\n".repeat(9)
        assertEquals(listOf(9 to ScriptErrorCode.BLOCK_TOO_DEEP), codes(deep))
        assertTrue(issues("IF 1 THEN\n".repeat(8) + "END_IF\n".repeat(8)).isEmpty())
        val many = (0..16).joinToString("") { "VAR \$v$it = 0\n" }
        assertEquals(listOf(17 to ScriptErrorCode.TOO_MANY_VARIABLES), codes(many))
        assertTrue(issues((0..15).joinToString("") { "VAR \$v$it = 0\n" }).isEmpty())
    }

    @Test
    fun commandsCarryExpressions() {
        val parsed = ScriptParser.parse("VAR \$i = 1 + 2\nWHILE (\$i < 5)\n\$i = \$i + 1\nEND_WHILE\n", KeyboardLayout.EN)
        val commands = parsed.lines.map { it.command }
        assertEquals(ScriptCommand.Var("i", "1 + 2"), commands[0])
        assertEquals(ScriptCommand.While("(\$i < 5)"), commands[1])
        assertEquals(ScriptCommand.Assign("i", "\$i + 1"), commands[2])
        assertEquals(ScriptCommand.EndWhile, commands[3])
    }

    private fun estimate(script: String, typing: Int = 10, start: Int = 0): Long? =
        ScriptParser.estimateDurationMs(ScriptParser.parse(script, KeyboardLayout.EN), typing, start)

    @Test
    fun estimatesFollowTheProgram() {
        assertEquals(100L, estimate("DELAY 100\n"))
        assertEquals(1030L, estimate("DELAY 1000\nSTRING abc\n", 10, 0))
        assertEquals(30L, estimate("VAR \$i = 0\nWHILE \$i < 3\nENTER\n\$i = \$i + 1\nEND_WHILE\n", 10, 0))
        assertEquals(10L, estimate("IF 0 THEN\nENTER\nENTER\nELSE\nENTER\nEND_IF\n", 10, 0))
        assertEquals(20L, estimate("IF 0 THEN\nENTER\nELSE IF 1 THEN\nENTER\nENTER\nEND_IF\n", 10, 0))
        assertEquals(40L, estimate("VAR \$n = 3\nENTER\nREPEAT \$n\n", 10, 0))
        assertEquals(50L, estimate("VAR \$ms = 50\nDELAY \$ms\n", 10, 0))
        assertEquals(1500L, estimate("ENTER\n", 10, 1490))
    }

    @Test
    fun estimateGivesUpOnRunawayLoops() {
        assertNull(estimate("WHILE TRUE\nENTER\nEND_WHILE\n"))
        assertNull(estimate("VAR \$z = 0\nVAR \$r = 1 / \$z\n"))
        assertFalse(estimate("ENTER\n") == null)
    }
}
