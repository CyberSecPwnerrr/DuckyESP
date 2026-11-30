package com.duckyesp.app.domain.editor

object TextSearch {
    fun findAll(text: String, query: String, ignoreCase: Boolean = true): List<IntRange> {
        if (query.isEmpty()) return emptyList()
        val out = ArrayList<IntRange>()
        var from = 0
        while (from <= text.length - query.length) {
            val idx = text.indexOf(query, from, ignoreCase)
            if (idx < 0) break
            out.add(idx until idx + query.length)
            from = idx + query.length
        }
        return out
    }

    fun nextIndex(matches: List<IntRange>, cursor: Int, forward: Boolean): Int {
        if (matches.isEmpty()) return -1
        return if (forward) {
            val i = matches.indexOfFirst { it.first >= cursor }
            if (i < 0) 0 else i
        } else {
            val i = matches.indexOfLast { it.first < cursor }
            if (i < 0) matches.lastIndex else i
        }
    }

    fun replaceRange(text: String, range: IntRange, replacement: String): String =
        text.substring(0, range.first) + replacement + text.substring(range.last + 1)

    fun replaceAll(text: String, query: String, replacement: String, ignoreCase: Boolean = true): Pair<String, Int> {
        val matches = findAll(text, query, ignoreCase)
        if (matches.isEmpty()) return text to 0
        val sb = StringBuilder()
        var last = 0
        for (m in matches) {
            sb.append(text, last, m.first)
            sb.append(replacement)
            last = m.last + 1
        }
        sb.append(text, last, text.length)
        return sb.toString() to matches.size
    }
}
