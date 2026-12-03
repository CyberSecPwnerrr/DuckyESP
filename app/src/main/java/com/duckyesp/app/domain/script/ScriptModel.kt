package com.duckyesp.app.domain.script

object ScriptLimits {
    const val MAX_BYTES = 32768
    const val MAX_LINE_BYTES = 512
    const val MAX_LINES = 4000
    const val MIN_DELAY_MS = 1
    const val MAX_DELAY_MS = 600000
    const val MAX_REPEAT = 1000
    const val MAX_DEFAULT_DELAY_MS = 10000
    const val MAX_TYPING_DELAY_MS = 1000
    const val DEFAULT_TYPING_DELAY_MS = 10
    const val MAX_VARIABLES = 16
    const val MAX_VARIABLE_NAME = 16
    const val MAX_BLOCK_DEPTH = 8
    const val MAX_EXPRESSION_DEPTH = 6
}

sealed interface ScriptCommand {
    data object Nop : ScriptCommand
    data class Text(val text: String, val newline: Boolean) : ScriptCommand
    data class Delay(val millis: Int, val expression: String? = null) : ScriptCommand
    data class Key(val modifiers: Int, val usage: Int, val hasKey: Boolean) : ScriptCommand
    data class Repeat(val count: Int, val expression: String? = null) : ScriptCommand
    data class DefaultDelay(val millis: Int) : ScriptCommand
    data class Hold(val modifiers: Int, val usage: Int, val hasKey: Boolean) : ScriptCommand
    data class Release(val modifiers: Int, val usage: Int, val hasKey: Boolean) : ScriptCommand
    data object ReleaseAll : ScriptCommand
    data class Var(val name: String, val expression: String) : ScriptCommand
    data class Assign(val name: String, val expression: String) : ScriptCommand
    data class If(val expression: String) : ScriptCommand
    data class ElseIf(val expression: String) : ScriptCommand
    data object Else : ScriptCommand
    data object EndIf : ScriptCommand
    data class While(val expression: String) : ScriptCommand
    data object EndWhile : ScriptCommand
}

val ScriptCommand.isControl: Boolean
    get() = this is ScriptCommand.Var || this is ScriptCommand.Assign || this is ScriptCommand.If ||
        this is ScriptCommand.ElseIf || this === ScriptCommand.Else || this === ScriptCommand.EndIf ||
        this is ScriptCommand.While || this === ScriptCommand.EndWhile

val ScriptCommand.usesExpression: Boolean
    get() = isControl || (this is ScriptCommand.Delay && expression != null) || (this is ScriptCommand.Repeat && expression != null)

enum class ScriptErrorCode(val id: Int, val title: String) {
    UNKNOWN_COMMAND(1, "Unknown command"),
    MISSING_ARGUMENT(2, "Missing argument"),
    INVALID_ARGUMENT(3, "Invalid argument"),
    UNMAPPABLE_CHARACTER(4, "Character not available on layout"),
    LINE_TOO_LONG(5, "Line too long"),
    REPEAT_WITHOUT_TARGET(6, "REPEAT without a command"),
    VALUE_OUT_OF_RANGE(7, "Value out of range"),
    TOO_MANY_LINES(8, "Too many lines"),
    INVALID_KEY_COMBINATION(9, "Invalid key combination"),
    INVALID_ENCODING(10, "Invalid text encoding"),
    UNEXPECTED_ARGUMENT(11, "Unexpected argument"),
    UNMATCHED_BLOCK(12, "Unmatched IF, ELSE or WHILE block"),
    BLOCK_TOO_DEEP(13, "Blocks nested too deeply"),
    TOO_MANY_VARIABLES(14, "Too many variables"),
    UNDEFINED_VARIABLE(15, "Unknown variable"),
    INVALID_EXPRESSION(16, "Invalid expression"),
    DIVISION_BY_ZERO(17, "Division by zero"),
    SCRIPT_TOO_LARGE(100, "Script too large");

    companion object {
        fun fromId(id: Int): ScriptErrorCode? = entries.firstOrNull { it.id == id }
    }
}

data class ScriptIssue(
    val line: Int,
    val column: Int,
    val code: ScriptErrorCode,
    val message: String
)

data class ParsedLine(
    val number: Int,
    val raw: String,
    val command: ScriptCommand?,
    val issue: ScriptIssue?
)

data class ParsedScript(val lines: List<ParsedLine>, val issues: List<ScriptIssue>) {
    val isValid: Boolean get() = issues.isEmpty()
    val lineCount: Int get() = lines.size
    val executableCount: Int
        get() = lines.count { it.command != null && it.command != ScriptCommand.Nop }
    val errorLines: Set<Int> get() = issues.map { it.line }.toSet()
}
