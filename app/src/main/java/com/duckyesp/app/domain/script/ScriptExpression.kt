package com.duckyesp.app.domain.script

sealed interface ExpressionResult {
    data class Value(val value: Int) : ExpressionResult
    data class Failure(val code: ScriptErrorCode, val offset: Int, val message: String) : ExpressionResult
}

object ScriptExpression {
    fun scanName(text: String, from: Int): Int {
        var n = 0
        while (from + n < text.length) {
            val c = text[from + n]
            val letter = c in 'a'..'z' || c in 'A'..'Z' || c == '_'
            val digit = c in '0'..'9'
            if (!(letter || (digit && n > 0))) break
            n++
        }
        return n
    }

    fun isValidName(name: String): Boolean =
        name.length in 1..ScriptLimits.MAX_VARIABLE_NAME && scanName(name, 0) == name.length

    fun evaluate(text: String, variables: Map<String, Int>?, runtime: Boolean): ExpressionResult =
        Evaluator(text, variables, runtime).run()

    private class Evaluator(
        private val s: String,
        private val vars: Map<String, Int>?,
        private val runtime: Boolean
    ) {
        private var pos = 0
        private var suppress = 0
        private var failure: ExpressionResult.Failure? = null

        fun run(): ExpressionResult {
            skip()
            var ok: Boolean
            var value = 0L
            if (pos >= s.length) {
                ok = fail(ScriptErrorCode.MISSING_ARGUMENT, pos, "Expression is missing")
            } else {
                val r = parseOr(0)
                ok = r != null
                if (r != null) value = r
            }
            if (ok) {
                skip()
                if (pos < s.length) ok = fail(ScriptErrorCode.INVALID_EXPRESSION, pos, "Unexpected '${s[pos]}' in expression")
            }
            return if (ok) ExpressionResult.Value(value.toInt()) else failure!!
        }

        private fun fail(code: ScriptErrorCode, offset: Int, message: String): Boolean {
            if (failure == null) failure = ExpressionResult.Failure(code, offset, message)
            return false
        }

        private fun skip() {
            while (pos < s.length && (s[pos] == ' ' || s[pos] == '\t')) pos++
        }

        private fun peek(c: Char) = pos < s.length && s[pos] == c

        private fun match2(a: Char, b: Char): Boolean {
            if (pos + 1 < s.length && s[pos] == a && s[pos + 1] == b) {
                pos += 2
                return true
            }
            return false
        }

        private fun narrow(value: Long): Long? {
            if (value < Int.MIN_VALUE || value > Int.MAX_VALUE) {
                if (runtime && suppress == 0) {
                    fail(ScriptErrorCode.VALUE_OUT_OF_RANGE, pos, "Number is outside the supported range")
                    return null
                }
                return value.toInt().toLong()
            }
            return value
        }

        private fun parseOr(depth: Int): Long? {
            var v = parseAnd(depth) ?: return null
            while (true) {
                skip()
                if (!match2('|', '|')) return v
                val lhs = v != 0L
                if (lhs) suppress++
                val r = parseAnd(depth)
                if (lhs) suppress--
                if (r == null) return null
                v = if (lhs || r != 0L) 1 else 0
            }
        }

        private fun parseAnd(depth: Int): Long? {
            var v = parseCompare(depth) ?: return null
            while (true) {
                skip()
                if (!match2('&', '&')) return v
                val lhs = v != 0L
                if (!lhs) suppress++
                val r = parseCompare(depth)
                if (!lhs) suppress--
                if (r == null) return null
                v = if (lhs && r != 0L) 1 else 0
            }
        }

        private fun parseCompare(depth: Int): Long? {
            var v = parseAdd(depth) ?: return null
            while (true) {
                skip()
                val op = when {
                    match2('=', '=') -> 1
                    match2('!', '=') -> 2
                    match2('<', '=') -> 3
                    match2('>', '=') -> 4
                    peek('<') -> { pos++; 5 }
                    peek('>') -> { pos++; 6 }
                    else -> return v
                }
                val r = parseAdd(depth) ?: return null
                val result = when (op) {
                    1 -> v == r
                    2 -> v != r
                    3 -> v <= r
                    4 -> v >= r
                    5 -> v < r
                    else -> v > r
                }
                v = if (result) 1 else 0
            }
        }

        private fun parseAdd(depth: Int): Long? {
            var v = parseMul(depth) ?: return null
            while (true) {
                skip()
                if (!peek('+') && !peek('-')) return v
                val plus = s[pos] == '+'
                pos++
                val r = parseMul(depth) ?: return null
                v = narrow(if (plus) v + r else v - r) ?: return null
            }
        }

        private fun parseMul(depth: Int): Long? {
            var v = parseUnary(depth) ?: return null
            while (true) {
                skip()
                if (!peek('*') && !peek('/') && !peek('%')) return v
                val op = s[pos]
                pos++
                val r = parseUnary(depth) ?: return null
                val t: Long = when {
                    op == '*' -> v * r
                    r == 0L -> {
                        if (runtime && suppress == 0) {
                            fail(ScriptErrorCode.DIVISION_BY_ZERO, pos, "Division by zero")
                            return null
                        }
                        0L
                    }
                    op == '/' -> v / r
                    else -> v % r
                }
                v = narrow(t) ?: return null
            }
        }

        private fun parseUnary(depth: Int): Long? {
            skip()
            if (peek('!') || peek('-')) {
                val logical = s[pos] == '!'
                if (depth + 1 > ScriptLimits.MAX_EXPRESSION_DEPTH) {
                    fail(ScriptErrorCode.INVALID_EXPRESSION, pos, "Expression is nested too deeply")
                    return null
                }
                pos++
                val r = parseUnary(depth + 1) ?: return null
                return if (logical) (if (r == 0L) 1 else 0) else narrow(-r)
            }
            return parsePrimary(depth)
        }

        private fun parsePrimary(depth: Int): Long? {
            skip()
            if (pos >= s.length) {
                fail(ScriptErrorCode.INVALID_EXPRESSION, pos, "Expression ends too early")
                return null
            }
            val c = s[pos]
            if (c == '(') {
                if (depth + 1 > ScriptLimits.MAX_EXPRESSION_DEPTH) {
                    fail(ScriptErrorCode.INVALID_EXPRESSION, pos, "Expression is nested too deeply")
                    return null
                }
                pos++
                val v = parseOr(depth + 1) ?: return null
                skip()
                if (!peek(')')) {
                    fail(ScriptErrorCode.INVALID_EXPRESSION, pos, "Missing closing parenthesis")
                    return null
                }
                pos++
                return v
            }
            if (c in '0'..'9') {
                val start = pos
                var n = 0L
                while (pos < s.length && s[pos] in '0'..'9') {
                    n = n * 10 + (s[pos] - '0')
                    if (n > Int.MAX_VALUE) {
                        fail(ScriptErrorCode.VALUE_OUT_OF_RANGE, start, "Number is outside the supported range")
                        return null
                    }
                    pos++
                }
                return n
            }
            if (c == '$') {
                val start = pos
                val n = scanName(s, pos + 1)
                if (n == 0 || n > ScriptLimits.MAX_VARIABLE_NAME) {
                    fail(ScriptErrorCode.INVALID_EXPRESSION, start, "Variable names use letters, digits and underscores")
                    return null
                }
                val name = s.substring(pos + 1, pos + 1 + n)
                val value: Int = if (vars != null) {
                    vars[name] ?: run {
                        fail(ScriptErrorCode.UNDEFINED_VARIABLE, start, "Unknown variable '\$$name'. Declare it with VAR first")
                        return null
                    }
                } else 0
                pos += 1 + n
                return value.toLong()
            }
            var n = 0
            while (pos + n < s.length && (s[pos + n] in 'A'..'Z' || s[pos + n] in 'a'..'z')) n++
            val word = s.substring(pos, pos + n)
            if (word == "TRUE") {
                pos += n
                return 1
            }
            if (word == "FALSE") {
                pos += n
                return 0
            }
            fail(ScriptErrorCode.INVALID_EXPRESSION, pos, "Unexpected '$c' in expression")
            return null
        }
    }
}
