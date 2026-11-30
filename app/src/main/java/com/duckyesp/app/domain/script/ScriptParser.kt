package com.duckyesp.app.domain.script

import com.duckyesp.app.domain.layout.HidModifiers
import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.layout.KeyboardLayoutMapper

object ScriptParser {
    private val namedKeys: Map<String, Int> = mapOf(
        "ENTER" to 0x28, "ESC" to 0x29, "ESCAPE" to 0x29, "BACKSPACE" to 0x2A, "TAB" to 0x2B,
        "SPACE" to 0x2C, "CAPSLOCK" to 0x39, "F1" to 0x3A, "F2" to 0x3B, "F3" to 0x3C,
        "F4" to 0x3D, "F5" to 0x3E, "F6" to 0x3F, "F7" to 0x40, "F8" to 0x41,
        "F9" to 0x42, "F10" to 0x43, "F11" to 0x44, "F12" to 0x45, "INSERT" to 0x49,
        "HOME" to 0x4A, "PAGEUP" to 0x4B, "DELETE" to 0x4C, "DEL" to 0x4C, "END" to 0x4D,
        "PAGEDOWN" to 0x4E, "RIGHT" to 0x4F, "LEFT" to 0x50, "DOWN" to 0x51, "UP" to 0x52,
        "MENU" to 0x65, "APP" to 0x65
    )

    private val modifierNames: Map<String, Int> = mapOf(
        "CTRL" to HidModifiers.LEFT_CTRL, "CONTROL" to HidModifiers.LEFT_CTRL,
        "SHIFT" to HidModifiers.LEFT_SHIFT, "ALT" to HidModifiers.LEFT_ALT,
        "GUI" to HidModifiers.LEFT_GUI, "WINDOWS" to HidModifiers.LEFT_GUI
    )

    val keywords: List<String> =
        listOf("REM", "STRING", "STRINGLN", "DELAY", "REPEAT") + namedKeys.keys + modifierNames.keys

    fun splitLines(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val parts = text.split('\n')
        val lines = if (text.endsWith('\n')) parts.dropLast(1) else parts
        return lines.map { it.removeSuffix("\r") }
    }

    fun parse(text: String, layout: KeyboardLayout): ParsedScript {
        val rawLines = splitLines(text)
        val lines = ArrayList<ParsedLine>(rawLines.size)
        val issues = ArrayList<ScriptIssue>()
        var repeatAllowed = false
        if (text.toByteArray(Charsets.UTF_8).size > ScriptLimits.MAX_BYTES) {
            issues.add(
                ScriptIssue(
                    1, 1, ScriptErrorCode.SCRIPT_TOO_LARGE,
                    "Script exceeds ${ScriptLimits.MAX_BYTES} bytes"
                )
            )
        }
        for ((index, raw) in rawLines.withIndex()) {
            val number = index + 1
            if (number > ScriptLimits.MAX_LINES) {
                val issue = ScriptIssue(
                    number, 1, ScriptErrorCode.TOO_MANY_LINES,
                    "Scripts may have at most ${ScriptLimits.MAX_LINES} lines"
                )
                issues.add(issue)
                lines.add(ParsedLine(number, raw, null, issue))
                break
            }
            val outcome = parseLine(raw, number, layout, repeatAllowed)
            if (outcome.issue != null) {
                issues.add(outcome.issue)
                repeatAllowed = false
            } else if (outcome.command != ScriptCommand.Nop) {
                repeatAllowed = outcome.command !is ScriptCommand.Repeat
            }
            lines.add(ParsedLine(number, raw, outcome.command, outcome.issue))
        }
        return ParsedScript(lines, issues)
    }

    fun validate(text: String, layout: KeyboardLayout): List<ScriptIssue> = parse(text, layout).issues

    fun estimateDurationMs(script: ParsedScript, typingDelayMs: Int, startDelayMs: Int = 0): Long {
        var total = startDelayMs.toLong()
        var last: ScriptCommand? = null
        for (line in script.lines) {
            val cmd = line.command ?: continue
            when (cmd) {
                ScriptCommand.Nop -> Unit
                is ScriptCommand.Repeat -> last?.let { total += cost(it, typingDelayMs) * cmd.count }
                else -> {
                    total += cost(cmd, typingDelayMs)
                    last = cmd
                }
            }
        }
        return total
    }

    private fun cost(cmd: ScriptCommand, typingDelayMs: Int): Long = when (cmd) {
        is ScriptCommand.Delay -> cmd.millis.toLong()
        is ScriptCommand.Key -> typingDelayMs.toLong()
        is ScriptCommand.Text -> {
            val chars = cmd.text.codePointCount(0, cmd.text.length) + if (cmd.newline) 1 else 0
            chars.toLong() * typingDelayMs
        }
        else -> 0L
    }

    fun suggest(word: String): String? {
        val upper = word.uppercase()
        if (upper != word && keywords.contains(upper)) return upper
        var best: String? = null
        var bestDistance = 3
        for (k in keywords) {
            val d = distance(upper, k)
            if (d < bestDistance) {
                bestDistance = d
                best = k
            }
        }
        return best
    }

    private fun distance(a: String, b: String): Int {
        val prev = IntArray(b.length + 1) { it }
        val cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
            }
            System.arraycopy(cur, 0, prev, 0, cur.size)
        }
        return prev[b.length]
    }

    private class Outcome(val command: ScriptCommand, val issue: ScriptIssue?)

    private fun fail(number: Int, column: Int, code: ScriptErrorCode, message: String) =
        Outcome(ScriptCommand.Nop, ScriptIssue(number, column, code, message))

    private fun isBlank(c: Char) = c == ' ' || c == '\t'

    private fun parseLine(raw: String, number: Int, layout: KeyboardLayout, repeatAllowed: Boolean): Outcome {
        if (raw.toByteArray(Charsets.UTF_8).size > ScriptLimits.MAX_LINE_BYTES) {
            return fail(number, 1, ScriptErrorCode.LINE_TOO_LONG, "Line exceeds ${ScriptLimits.MAX_LINE_BYTES} bytes")
        }
        var i = 0
        while (i < raw.length && isBlank(raw[i])) i++
        if (i == raw.length) return Outcome(ScriptCommand.Nop, null)
        val wordStart = i
        while (i < raw.length && !isBlank(raw[i])) i++
        val word = raw.substring(wordStart, i)
        val hasSeparator = i < raw.length
        val rest = if (hasSeparator) raw.substring(i + 1) else ""
        val restColumn = (if (hasSeparator) i + 2 else raw.length + 1)

        if (word == "REM") return Outcome(ScriptCommand.Nop, null)

        if (word == "STRING" || word == "STRINGLN") {
            val newline = word == "STRINGLN"
            if (!newline && rest.isEmpty()) {
                return fail(number, restColumn, ScriptErrorCode.MISSING_ARGUMENT, "STRING needs text to type")
            }
            val bad = KeyboardLayoutMapper.firstUnmappable(layout, rest)
            if (bad != null) {
                val cp = rest.codePointAt(bad)
                val shown = String(Character.toChars(cp))
                return fail(
                    number, restColumn + bad, ScriptErrorCode.UNMAPPABLE_CHARACTER,
                    "'$shown' cannot be typed on the ${layout.label} layout"
                )
            }
            return Outcome(ScriptCommand.Text(rest, newline), null)
        }

        val arg = rest.trim { isBlank(it) }

        if (word == "DELAY") {
            return when (val n = parseNumber(arg, ScriptLimits.MIN_DELAY_MS, ScriptLimits.MAX_DELAY_MS, number, restColumn, "DELAY")) {
                is NumberResult.Ok -> Outcome(ScriptCommand.Delay(n.value), null)
                is NumberResult.Bad -> Outcome(ScriptCommand.Nop, n.issue)
            }
        }
        if (word == "REPEAT") {
            if (!repeatAllowed) {
                return fail(number, 1, ScriptErrorCode.REPEAT_WITHOUT_TARGET, "REPEAT must directly follow a command")
            }
            return when (val n = parseNumber(arg, 1, ScriptLimits.MAX_REPEAT, number, restColumn, "REPEAT")) {
                is NumberResult.Ok -> Outcome(ScriptCommand.Repeat(n.value), null)
                is NumberResult.Bad -> Outcome(ScriptCommand.Nop, n.issue)
            }
        }

        namedKeys[word]?.let { usage ->
            if (arg.isNotEmpty()) {
                return fail(number, restColumn, ScriptErrorCode.UNEXPECTED_ARGUMENT, "$word does not take an argument")
            }
            return Outcome(ScriptCommand.Key(0, usage, true), null)
        }

        val mods = parseModifierWord(word)
        if (mods != null) {
            if (arg.isEmpty()) return Outcome(ScriptCommand.Key(mods, 0, false), null)
            namedKeys[arg]?.let { return Outcome(ScriptCommand.Key(mods, it, true), null) }
            if (arg.codePointCount(0, arg.length) != 1) {
                return fail(
                    number, restColumn, ScriptErrorCode.INVALID_KEY_COMBINATION,
                    "$word expects a single character or key name such as ENTER or F4"
                )
            }
            var cp = arg.codePointAt(0)
            if (cp in 'A'.code..'Z'.code) cp = cp - 'A'.code + 'a'.code
            val ks = KeyboardLayoutMapper.lookup(layout, cp)
                ?: return fail(
                    number, restColumn, ScriptErrorCode.UNMAPPABLE_CHARACTER,
                    "'${String(Character.toChars(cp))}' cannot be typed on the ${layout.label} layout"
                )
            return Outcome(ScriptCommand.Key(mods or ks.modifiers, ks.usage, true), null)
        }

        val hint = suggest(word)?.let { " Did you mean $it?" } ?: ""
        return fail(number, wordStart + 1, ScriptErrorCode.UNKNOWN_COMMAND, "Unknown command '$word'.$hint")
    }

    private sealed interface NumberResult {
        data class Ok(val value: Int) : NumberResult
        data class Bad(val issue: ScriptIssue) : NumberResult
    }

    private fun parseNumber(arg: String, min: Int, max: Int, number: Int, column: Int, name: String): NumberResult {
        if (arg.isEmpty()) {
            return NumberResult.Bad(ScriptIssue(number, column, ScriptErrorCode.MISSING_ARGUMENT, "$name needs a number"))
        }
        var value = 0L
        for ((offset, c) in arg.withIndex()) {
            if (c !in '0'..'9') {
                return NumberResult.Bad(
                    ScriptIssue(number, column + offset, ScriptErrorCode.INVALID_ARGUMENT, "'$arg' is not a whole number")
                )
            }
            value = value * 10 + (c - '0')
            if (value > 0xFFFFFFFFL) break
        }
        if (value < min || value > max) {
            return NumberResult.Bad(
                ScriptIssue(number, column, ScriptErrorCode.VALUE_OUT_OF_RANGE, "$name must be between $min and $max")
            )
        }
        return NumberResult.Ok(value.toInt())
    }

    private fun parseModifierWord(word: String): Int? {
        var mods = 0
        for (token in word.split('-')) {
            val bit = modifierNames[token] ?: return null
            if (mods and bit != 0) return null
            mods = mods or bit
        }
        return if (mods == 0) null else mods
    }
}
