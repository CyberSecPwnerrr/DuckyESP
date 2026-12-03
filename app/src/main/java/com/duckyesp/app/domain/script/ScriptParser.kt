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
        "MENU" to 0x65, "APP" to 0x65, "PRINTSCREEN" to 0x46, "SCROLLLOCK" to 0x47, "PAUSE" to 0x48,
        "BREAK" to 0x48, "NUMLOCK" to 0x53, "KP_SLASH" to 0x54, "KP_ASTERISK" to 0x55, "KP_MINUS" to 0x56,
        "KP_PLUS" to 0x57, "KP_ENTER" to 0x58, "KP_1" to 0x59, "KP_2" to 0x5A, "KP_3" to 0x5B,
        "KP_4" to 0x5C, "KP_5" to 0x5D, "KP_6" to 0x5E, "KP_7" to 0x5F, "KP_8" to 0x60,
        "KP_9" to 0x61, "KP_0" to 0x62, "KP_DOT" to 0x63, "KP_EQUAL" to 0x67, "F13" to 0x68,
        "F14" to 0x69, "F15" to 0x6A, "F16" to 0x6B, "F17" to 0x6C, "F18" to 0x6D,
        "F19" to 0x6E, "F20" to 0x6F, "F21" to 0x70, "F22" to 0x71, "F23" to 0x72,
        "F24" to 0x73, "UPARROW" to 0x52, "DOWNARROW" to 0x51, "LEFTARROW" to 0x50, "RIGHTARROW" to 0x4F,
        "PAGE_UP" to 0x4B, "PAGE_DOWN" to 0x4E, "CAPS_LOCK" to 0x39, "NUM_LOCK" to 0x53, "SCROLL_LOCK" to 0x47,
        "PRINT_SCREEN" to 0x46, "POWER" to 0x66, "HELP" to 0x75, "SELECT" to 0x77, "UNDO" to 0x7A,
        "CUT" to 0x7B, "COPY" to 0x7C, "PASTE" to 0x7D, "FIND" to 0x7E, "MUTE" to 0x7F
    )

    private val modifierNames: Map<String, Int> = mapOf(
        "CTRL" to HidModifiers.LEFT_CTRL, "CONTROL" to HidModifiers.LEFT_CTRL,
        "SHIFT" to HidModifiers.LEFT_SHIFT, "ALT" to HidModifiers.LEFT_ALT,
        "GUI" to HidModifiers.LEFT_GUI, "WINDOWS" to HidModifiers.LEFT_GUI, "WIN" to HidModifiers.LEFT_GUI,
        "COMMAND" to HidModifiers.LEFT_GUI, "CMD" to HidModifiers.LEFT_GUI, "SUPER" to HidModifiers.LEFT_GUI,
        "META" to HidModifiers.LEFT_GUI, "OPTION" to HidModifiers.LEFT_ALT, "OPT" to HidModifiers.LEFT_ALT,
        "RCTRL" to 0x10, "RCONTROL" to 0x10, "RSHIFT" to 0x20, "RALT" to 0x40, "ALTGR" to 0x40,
        "RGUI" to 0x80, "RWINDOWS" to 0x80, "RCOMMAND" to 0x80, "RSUPER" to 0x80, "ROPTION" to 0x40
    )

    val keywords: List<String> =
        listOf(
            "REM", "STRING", "STRINGLN", "DELAY", "DEFAULT_DELAY", "DEFAULT_CHAR_DELAY", "REPEAT", "HOLD", "RELEASE", "REM_BLOCK", "END_REM",
            "VAR", "IF", "THEN", "ELSE", "END_IF", "WHILE", "END_WHILE"
        ) + namedKeys.keys + modifierNames.keys

    fun splitLines(text: String): List<String> {
        if (text.isEmpty()) return emptyList()
        val parts = text.split('\n')
        val lines = if (text.endsWith('\n')) parts.dropLast(1) else parts
        return lines.map { it.removeSuffix("\r") }
    }

    private enum class ControlKind { NONE, IF, ELSE_IF, ELSE, END_IF, WHILE, END_WHILE }

    private class OpenBlock(val kind: ControlKind, var elseSeen: Boolean, val line: Int)

    private fun firstWord(raw: String): Pair<String, Int> {
        var i = 0
        while (i < raw.length && isBlank(raw[i])) i++
        val start = i
        while (i < raw.length && !isBlank(raw[i])) i++
        return raw.substring(start, i) to i
    }

    private fun classifyControl(raw: String): ControlKind {
        val (word, end) = firstWord(raw)
        return when (word) {
            "IF" -> ControlKind.IF
            "WHILE" -> ControlKind.WHILE
            "END_IF" -> ControlKind.END_IF
            "END_WHILE" -> ControlKind.END_WHILE
            "ELSE" -> {
                val rest = raw.substring(end).trim { isBlank(it) }
                if (rest == "IF" || rest.startsWith("IF ") || rest.startsWith("IF\t")) ControlKind.ELSE_IF else ControlKind.ELSE
            }
            else -> ControlKind.NONE
        }
    }

    private fun parseVarHeader(raw: String): Pair<String, String>? {
        val (word, end) = firstWord(raw)
        if (word != "VAR" || end >= raw.length) return null
        var i = end
        while (i < raw.length && isBlank(raw[i])) i++
        if (i >= raw.length || raw[i] != '$') return null
        val n = ScriptExpression.scanName(raw, i + 1)
        if (n == 0 || n > ScriptLimits.MAX_VARIABLE_NAME) return null
        val name = raw.substring(i + 1, i + 1 + n)
        i += 1 + n
        while (i < raw.length && isBlank(raw[i])) i++
        if (i >= raw.length || raw[i] != '=' || (i + 1 < raw.length && raw[i + 1] == '=')) return null
        val expr = raw.substring(i + 1).trim { isBlank(it) }
        return if (expr.isEmpty()) null else name to expr
    }

    fun parse(text: String, layout: KeyboardLayout): ParsedScript {
        val rawLines = splitLines(text)
        val lines = ArrayList<ParsedLine>(rawLines.size)
        val issues = ArrayList<ScriptIssue>()
        var repeatAllowed = false
        var inBlock = false
        val variables = HashMap<String, Int>()
        val stack = ArrayList<OpenBlock>()
        var overflow = 0
        var truncated = false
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
                truncated = true
                break
            }
            val word = raw.trim { isBlank(it) }
            if (inBlock) {
                inBlock = word != "END_REM"
                lines.add(ParsedLine(number, raw, ScriptCommand.Nop, null))
                continue
            }
            if (word == "REM_BLOCK") {
                inBlock = true
                lines.add(ParsedLine(number, raw, ScriptCommand.Nop, null))
                continue
            }
            val outcome = parseLine(raw, number, layout, repeatAllowed, variables)
            var issue = outcome.issue
            var command = outcome.command
            val header = parseVarHeader(raw)
            if (header != null && !variables.containsKey(header.first)) {
                if (variables.size >= ScriptLimits.MAX_VARIABLES) {
                    if (issue == null) {
                        issue = ScriptIssue(
                            number, 1, ScriptErrorCode.TOO_MANY_VARIABLES,
                            "Scripts may use at most ${ScriptLimits.MAX_VARIABLES} variables"
                        )
                        command = ScriptCommand.Nop
                    }
                } else {
                    variables[header.first] = 0
                }
            }
            var blockIssue: ScriptIssue? = null
            when (classifyControl(raw)) {
                ControlKind.IF, ControlKind.WHILE -> {
                    if (stack.size >= ScriptLimits.MAX_BLOCK_DEPTH) {
                        overflow++
                        blockIssue = ScriptIssue(
                            number, 1, ScriptErrorCode.BLOCK_TOO_DEEP,
                            "Blocks can be nested at most ${ScriptLimits.MAX_BLOCK_DEPTH} levels deep"
                        )
                    } else {
                        stack.add(OpenBlock(classifyControl(raw), false, number))
                    }
                }
                ControlKind.ELSE_IF, ControlKind.ELSE -> {
                    val kind = classifyControl(raw)
                    val top = stack.lastOrNull()
                    if (overflow == 0) {
                        if (top == null || top.kind != ControlKind.IF || top.elseSeen) {
                            blockIssue = ScriptIssue(
                                number, 1, ScriptErrorCode.UNMATCHED_BLOCK,
                                if (top != null && top.kind == ControlKind.IF && top.elseSeen) "Nothing may follow ELSE except END_IF"
                                else "ELSE has no matching IF"
                            )
                        } else if (kind == ControlKind.ELSE) {
                            top.elseSeen = true
                        }
                    }
                }
                ControlKind.END_IF, ControlKind.END_WHILE -> {
                    val kind = classifyControl(raw)
                    val expected = if (kind == ControlKind.END_IF) ControlKind.IF else ControlKind.WHILE
                    if (overflow > 0) {
                        overflow--
                    } else if (stack.isEmpty() || stack.last().kind != expected) {
                        blockIssue = ScriptIssue(
                            number, 1, ScriptErrorCode.UNMATCHED_BLOCK,
                            if (kind == ControlKind.END_IF) "END_IF has no matching IF" else "END_WHILE has no matching WHILE"
                        )
                    } else {
                        stack.removeAt(stack.lastIndex)
                    }
                }
                ControlKind.NONE -> Unit
            }
            if (issue == null && blockIssue != null) {
                issue = blockIssue
                command = ScriptCommand.Nop
            }
            if (issue != null) {
                issues.add(issue)
                repeatAllowed = false
            } else if (command != ScriptCommand.Nop) {
                repeatAllowed = command !is ScriptCommand.Repeat && !command.isControl
            }
            lines.add(ParsedLine(number, raw, command, issue))
        }
        if (!truncated) {
            for (open in stack.asReversed()) {
                issues.add(
                    ScriptIssue(
                        open.line, 1, ScriptErrorCode.UNMATCHED_BLOCK,
                        if (open.kind == ControlKind.IF) "IF is never closed with END_IF" else "WHILE is never closed with END_WHILE"
                    )
                )
            }
        }
        return ParsedScript(lines, issues)
    }

    fun validate(text: String, layout: KeyboardLayout): List<ScriptIssue> = parse(text, layout).issues

    private const val ESTIMATE_STEP_LIMIT = 200_000

    fun estimateDurationMs(script: ParsedScript, typingDelayMs: Int, startDelayMs: Int = 0): Long? {
        val commands = script.lines.mapNotNull { it.command }.filter { it != ScriptCommand.Nop }
        val vars = HashMap<String, Int>()
        for (c in commands) if (c is ScriptCommand.Var) vars[c.name] = 0
        class Frame(val isWhile: Boolean, val index: Int)
        val frames = ArrayList<Frame>()
        var total = startDelayMs.toLong()
        var delay = typingDelayMs
        var last: ScriptCommand? = null
        var ip = 0
        var steps = 0

        fun eval(expression: String): Int? =
            (ScriptExpression.evaluate(expression, vars, true) as? ExpressionResult.Value)?.value

        fun skip(from: Int, stopAtBranch: Boolean, closer: ScriptCommand): Int? {
            var depth = 0
            var i = from
            while (i < commands.size) {
                val c = commands[i]
                when {
                    c is ScriptCommand.If || c is ScriptCommand.While -> depth++
                    c === ScriptCommand.EndIf || c === ScriptCommand.EndWhile -> {
                        if (depth == 0) return if (c === closer) i else null
                        depth--
                    }
                    c is ScriptCommand.ElseIf || c === ScriptCommand.Else -> if (depth == 0 && stopAtBranch) return i
                }
                i++
            }
            return null
        }

        while (ip < commands.size) {
            if (++steps > ESTIMATE_STEP_LIMIT) return null
            when (val cmd = commands[ip]) {
                ScriptCommand.Nop -> ip++
                is ScriptCommand.DefaultDelay -> {
                    delay = cmd.millis
                    ip++
                }
                is ScriptCommand.Repeat -> {
                    val count = if (cmd.expression != null) eval(cmd.expression) ?: return null else cmd.count
                    if (count < 1 || count > ScriptLimits.MAX_REPEAT) return null
                    last?.let { total += cost(it, delay) * count }
                    ip++
                }
                is ScriptCommand.Delay -> {
                    val ms = if (cmd.expression != null) eval(cmd.expression) ?: return null else cmd.millis
                    if (ms < ScriptLimits.MIN_DELAY_MS || ms > ScriptLimits.MAX_DELAY_MS) return null
                    total += ms
                    last = ScriptCommand.Delay(ms)
                    ip++
                }
                is ScriptCommand.Var -> {
                    vars[cmd.name] = eval(cmd.expression) ?: return null
                    last = null
                    ip++
                }
                is ScriptCommand.Assign -> {
                    if (!vars.containsKey(cmd.name)) return null
                    vars[cmd.name] = eval(cmd.expression) ?: return null
                    last = null
                    ip++
                }
                is ScriptCommand.If, is ScriptCommand.ElseIf -> {
                    last = null
                    var current = ip
                    while (true) {
                        val expression = when (val c = commands[current]) {
                            is ScriptCommand.If -> c.expression
                            is ScriptCommand.ElseIf -> c.expression
                            else -> return null
                        }
                        if ((eval(expression) ?: return null) != 0) {
                            frames.add(Frame(false, current))
                            ip = current + 1
                            break
                        }
                        val next = skip(current + 1, true, ScriptCommand.EndIf) ?: return null
                        val found = commands[next]
                        if (found === ScriptCommand.EndIf) {
                            ip = next + 1
                            break
                        }
                        if (found === ScriptCommand.Else) {
                            frames.add(Frame(false, next))
                            ip = next + 1
                            break
                        }
                        current = next
                    }
                }
                ScriptCommand.Else -> {
                    last = null
                    if (frames.isEmpty() || frames.last().isWhile) return null
                    val end = skip(ip + 1, false, ScriptCommand.EndIf) ?: return null
                    frames.removeAt(frames.lastIndex)
                    ip = end + 1
                }
                ScriptCommand.EndIf -> {
                    last = null
                    if (frames.isEmpty() || frames.last().isWhile) return null
                    frames.removeAt(frames.lastIndex)
                    ip++
                }
                is ScriptCommand.While -> {
                    last = null
                    if ((eval(cmd.expression) ?: return null) != 0) {
                        frames.add(Frame(true, ip))
                        ip++
                    } else {
                        ip = (skip(ip + 1, false, ScriptCommand.EndWhile) ?: return null) + 1
                    }
                }
                ScriptCommand.EndWhile -> {
                    last = null
                    if (frames.isEmpty() || !frames.last().isWhile) return null
                    ip = frames.removeAt(frames.lastIndex).index
                }
                else -> {
                    total += cost(cmd, delay)
                    last = cmd
                    ip++
                }
            }
        }
        return total
    }

    private fun cost(cmd: ScriptCommand, typingDelayMs: Int): Long = when (cmd) {
        is ScriptCommand.Delay -> cmd.millis.toLong()
        is ScriptCommand.Key, is ScriptCommand.Hold, is ScriptCommand.Release, ScriptCommand.ReleaseAll -> typingDelayMs.toLong()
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

    private fun parseLine(
        raw: String,
        number: Int,
        layout: KeyboardLayout,
        repeatAllowed: Boolean,
        vars: Map<String, Int>
    ): Outcome {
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

        if (word == "REM" || word == "REM_BLOCK" || word == "END_REM") return Outcome(ScriptCommand.Nop, null)

        if (raw[wordStart] == '$') {
            return parseAssignment(raw.substring(wordStart), number, wordStart + 1, vars, false)
        }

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

        if (word == "VAR") return parseAssignment(arg, number, restColumn, vars, true)
        if (word == "IF") return parseCondition(arg, true, number, restColumn, vars, "IF") { ScriptCommand.If(it) }
        if (word == "ELSE") {
            if (arg.isEmpty()) return Outcome(ScriptCommand.Else, null)
            if (arg == "IF" || arg.startsWith("IF ") || arg.startsWith("IF\t")) {
                val cond = arg.substring(2).trim { isBlank(it) }
                return parseCondition(cond, true, number, restColumn + 2, vars, "ELSE IF") { ScriptCommand.ElseIf(it) }
            }
            return fail(number, restColumn, ScriptErrorCode.UNEXPECTED_ARGUMENT, "ELSE does not take an argument. Use ELSE IF ... THEN")
        }
        if (word == "END_IF" || word == "END_WHILE") {
            if (arg.isNotEmpty()) return fail(number, restColumn, ScriptErrorCode.UNEXPECTED_ARGUMENT, "$word does not take an argument")
            return Outcome(if (word == "END_IF") ScriptCommand.EndIf else ScriptCommand.EndWhile, null)
        }
        if (word == "WHILE") return parseCondition(arg, false, number, restColumn, vars, "WHILE") { ScriptCommand.While(it) }

        if (word == "DELAY") {
            if (isExpressionArgument(arg)) {
                checkExpression(arg, number, restColumn, vars)?.let { return Outcome(ScriptCommand.Nop, it) }
                return Outcome(ScriptCommand.Delay(0, arg), null)
            }
            return when (val n = parseNumber(arg, ScriptLimits.MIN_DELAY_MS, ScriptLimits.MAX_DELAY_MS, number, restColumn, "DELAY")) {
                is NumberResult.Ok -> Outcome(ScriptCommand.Delay(n.value), null)
                is NumberResult.Bad -> Outcome(ScriptCommand.Nop, n.issue)
            }
        }
        if (word == "DEFAULT_DELAY" || word == "DEFAULTDELAY" || word == "DEFAULT_CHAR_DELAY" || word == "DEFAULTCHARDELAY") {
            return when (val n = parseNumber(arg, 0, ScriptLimits.MAX_DEFAULT_DELAY_MS, number, restColumn, word)) {
                is NumberResult.Ok -> Outcome(ScriptCommand.DefaultDelay(n.value), null)
                is NumberResult.Bad -> Outcome(ScriptCommand.Nop, n.issue)
            }
        }
        if (word == "HOLD") {
            if (arg.isEmpty()) {
                return fail(number, restColumn, ScriptErrorCode.MISSING_ARGUMENT, "HOLD needs a key")
            }
            return parseKeySpec(word, arg, 0, number, restColumn, layout) { m, u, h -> ScriptCommand.Hold(m, u, h) }
        }
        if (word == "RELEASE") {
            if (arg.isEmpty()) return Outcome(ScriptCommand.ReleaseAll, null)
            return parseKeySpec(word, arg, 0, number, restColumn, layout) { m, u, h -> ScriptCommand.Release(m, u, h) }
        }
        if (word == "REPEAT") {
            if (!repeatAllowed) {
                return fail(number, 1, ScriptErrorCode.REPEAT_WITHOUT_TARGET, "REPEAT must directly follow a command")
            }
            if (isExpressionArgument(arg)) {
                checkExpression(arg, number, restColumn, vars)?.let { return Outcome(ScriptCommand.Nop, it) }
                return Outcome(ScriptCommand.Repeat(0, arg), null)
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
            return parseKeySpec(word, arg, mods, number, restColumn, layout) { m, u, h -> ScriptCommand.Key(m, u, h) }
        }

        val hint = suggest(word)?.let { " Did you mean $it?" } ?: ""
        return fail(number, wordStart + 1, ScriptErrorCode.UNKNOWN_COMMAND, "Unknown command '$word'.$hint")
    }

    private fun parseKeySpec(
        word: String,
        arg: String,
        initialMods: Int,
        number: Int,
        column: Int,
        layout: KeyboardLayout,
        build: (Int, Int, Boolean) -> ScriptCommand
    ): Outcome {
        var mods = initialMods
        var rest = arg
        while (true) {
            val trimmed = rest.trimStart { isBlank(it) }
            var end = 0
            while (end < trimmed.length && !isBlank(trimmed[end])) end++
            val token = trimmed.substring(0, end)
            val bit = if (token.isEmpty()) null else parseModifierWord(token)
            if (bit == null || mods and bit != 0) {
                rest = trimmed
                break
            }
            mods = mods or bit
            rest = trimmed.substring(end)
        }
        rest = rest.trim { isBlank(it) }
        val col = column + (arg.length - arg.trimStart { isBlank(it) }.length).coerceAtLeast(0) + (arg.trim { isBlank(it) }.length - rest.length)
        if (rest.isEmpty()) return Outcome(build(mods, 0, false), null)
        namedKeys[rest]?.let { return Outcome(build(mods, it, true), null) }
        if (rest.codePointCount(0, rest.length) != 1) {
            return fail(
                number, col, ScriptErrorCode.INVALID_KEY_COMBINATION,
                "$word expects a single character or key name such as ENTER or F4"
            )
        }
        var cp = rest.codePointAt(0)
        if (cp in 'A'.code..'Z'.code) cp = cp - 'A'.code + 'a'.code
        val ks = KeyboardLayoutMapper.lookup(layout, cp)
            ?: return fail(
                number, col, ScriptErrorCode.UNMAPPABLE_CHARACTER,
                "'${String(Character.toChars(cp))}' cannot be typed on the ${layout.label} layout"
            )
        return Outcome(build(mods or ks.modifiers, ks.usage, true), null)
    }

    private fun isExpressionArgument(arg: String) = arg.isNotEmpty() && (arg[0] == '$' || arg[0] == '(')

    private fun checkExpression(expression: String, number: Int, column: Int, vars: Map<String, Int>): ScriptIssue? =
        when (val r = ScriptExpression.evaluate(expression, vars, false)) {
            is ExpressionResult.Value -> null
            is ExpressionResult.Failure -> ScriptIssue(number, column + r.offset, r.code, r.message)
        }

    private fun parseAssignment(s: String, number: Int, column: Int, vars: Map<String, Int>, declaring: Boolean): Outcome {
        val keyword = if (declaring) "VAR" else "Assignment"
        if (s.isEmpty()) return fail(number, column, ScriptErrorCode.MISSING_ARGUMENT, "VAR needs a name and a value, for example VAR \$count = 0")
        if (s[0] != '$') return fail(number, column, ScriptErrorCode.INVALID_ARGUMENT, "Variable names start with \$")
        val n = ScriptExpression.scanName(s, 1)
        if (n == 0 || n > ScriptLimits.MAX_VARIABLE_NAME) {
            return fail(number, column, ScriptErrorCode.INVALID_ARGUMENT, "Variable names use up to ${ScriptLimits.MAX_VARIABLE_NAME} letters, digits and underscores")
        }
        val name = s.substring(1, 1 + n)
        var i = 1 + n
        while (i < s.length && isBlank(s[i])) i++
        if (i >= s.length || s[i] != '=' || (i + 1 < s.length && s[i + 1] == '=')) {
            return fail(number, column + minOf(i, s.length), ScriptErrorCode.INVALID_ARGUMENT, "$keyword needs '=' after the variable name")
        }
        i++
        val expression = s.substring(i).trim { isBlank(it) }
        if (expression.isEmpty()) return fail(number, column + i, ScriptErrorCode.MISSING_ARGUMENT, "$keyword needs a value")
        if (!declaring && !vars.containsKey(name)) {
            return fail(number, column, ScriptErrorCode.UNDEFINED_VARIABLE, "Unknown variable '\$$name'. Declare it with VAR first")
        }
        val exprColumn = column + (s.length - s.substring(i).trimStart { isBlank(it) }.length)
        checkExpression(expression, number, exprColumn, vars)?.let { return Outcome(ScriptCommand.Nop, it) }
        return Outcome(if (declaring) ScriptCommand.Var(name, expression) else ScriptCommand.Assign(name, expression), null)
    }

    private fun parseCondition(
        arg: String,
        needThen: Boolean,
        number: Int,
        column: Int,
        vars: Map<String, Int>,
        keyword: String,
        build: (String) -> ScriptCommand
    ): Outcome {
        if (arg.isEmpty()) return fail(number, column, ScriptErrorCode.MISSING_ARGUMENT, "$keyword needs a condition")
        var expression = arg
        if (needThen) {
            val hasThen = expression.endsWith("THEN") &&
                (expression.length == 4 || isBlank(expression[expression.length - 5]) || expression[expression.length - 5] == ')')
            if (!hasThen) return fail(number, column + arg.length, ScriptErrorCode.INVALID_ARGUMENT, "$keyword must end with THEN")
            expression = expression.dropLast(4).trimEnd { isBlank(it) }
        }
        if (expression.isEmpty()) return fail(number, column, ScriptErrorCode.MISSING_ARGUMENT, "$keyword needs a condition")
        checkExpression(expression, number, column, vars)?.let { return Outcome(ScriptCommand.Nop, it) }
        return Outcome(build(expression), null)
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
