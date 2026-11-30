package com.duckyesp.app.domain.script

object ScriptLimits {
    const val MAX_BYTES = 32768
    const val MAX_LINE_BYTES = 512
    const val MAX_LINES = 4000
    const val MIN_DELAY_MS = 1
    const val MAX_DELAY_MS = 600000
    const val MAX_REPEAT = 1000
    const val MAX_TYPING_DELAY_MS = 1000
    const val DEFAULT_TYPING_DELAY_MS = 10
}

sealed interface ScriptCommand {
    data object Nop : ScriptCommand
    data class Text(val text: String, val newline: Boolean) : ScriptCommand
    data class Delay(val millis: Int) : ScriptCommand
    data class Key(val modifiers: Int, val usage: Int, val hasKey: Boolean) : ScriptCommand
    data class Repeat(val count: Int) : ScriptCommand
}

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
