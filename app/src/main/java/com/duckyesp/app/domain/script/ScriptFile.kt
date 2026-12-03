package com.duckyesp.app.domain.script

import com.duckyesp.app.domain.layout.KeyboardLayout

data class ScriptDocument(
    val name: String,
    val layout: KeyboardLayout,
    val typingDelayMs: Int,
    val content: String,
    val formatVersion: Int = ScriptFileFormat.CURRENT_VERSION
)

class ScriptFileException(message: String) : Exception(message)

object ScriptFileFormat {
    const val EXTENSION = "duckyesp"
    const val MAGIC = "#DUCKYESP"
    const val SEPARATOR = "---"
    const val CURRENT_VERSION = 1

    fun encode(doc: ScriptDocument): String {
        val safeName = doc.name.replace('\r', ' ').replace('\n', ' ').trim()
        return buildString {
            append(MAGIC).append('\n')
            append("version: ").append(doc.formatVersion).append('\n')
            append("name: ").append(safeName).append('\n')
            append("layout: ").append(doc.layout.name).append('\n')
            append("typingDelay: ").append(doc.typingDelayMs).append('\n')
            append(SEPARATOR).append('\n')
            append(doc.content)
        }
    }

    fun looksLikeDuckyEsp(text: String): Boolean =
        text.removePrefix("\uFEFF")
            .lineSequence()
            .firstOrNull()
            ?.trim() == MAGIC

    fun decode(
        text: String,
        fallbackName: String,
        defaultLayout: KeyboardLayout = KeyboardLayout.EN,
        defaultTypingDelayMs: Int = ScriptLimits.DEFAULT_TYPING_DELAY_MS
    ): ScriptDocument {
        val clean = text.removePrefix("\uFEFF")

        if (!looksLikeDuckyEsp(clean)) {
            return ScriptDocument(
                name = fallbackName.ifBlank { "Imported script" },
                layout = defaultLayout,
                typingDelayMs = defaultTypingDelayMs,
                content = clean
            )
        }

        var pos = clean.indexOf('\n')
        if (pos < 0) throw ScriptFileException("Missing header")
        pos += 1

        val meta = HashMap<String, String>()
        var foundSeparator = false

        while (pos <= clean.length) {
            val lineEnd = clean.indexOf('\n', pos)
            val stop = if (lineEnd < 0) clean.length else lineEnd
            val line = clean.substring(pos, stop).removeSuffix("\r")

            pos = if (lineEnd < 0) clean.length + 1 else lineEnd + 1

            if (line.trim() == SEPARATOR) {
                foundSeparator = true
                break
            }

            if (line.isNotBlank()) {
                val colon = line.indexOf(':')
                if (colon <= 0) {
                    throw ScriptFileException("Malformed header line: '$line'")
                }

                val key = line.substring(0, colon).trim()
                if (key.isEmpty()) {
                    throw ScriptFileException("Malformed header line: '$line'")
                }

                if (meta.containsKey(key)) {
                    throw ScriptFileException("Duplicate header field '$key'")
                }

                meta[key] = line.substring(colon + 1).trim()
            }

            if (lineEnd < 0) break
        }

        if (!foundSeparator) {
            throw ScriptFileException("Missing '$SEPARATOR' separator after header")
        }

        val content = if (pos >= clean.length) "" else clean.substring(pos)

        val version = meta["version"]?.toIntOrNull()
            ?: throw ScriptFileException("Missing or invalid version")

        if (version < 1 || version > CURRENT_VERSION) {
            throw ScriptFileException("Unsupported file version $version")
        }

        val layout = meta["layout"]?.let {
            KeyboardLayout.fromName(it)
                ?: throw ScriptFileException("Unknown layout '$it'")
        } ?: defaultLayout

        val delay = meta["typingDelay"]?.let {
            val v = it.toIntOrNull()
                ?: throw ScriptFileException("Invalid typing delay '$it'")

            if (v !in 0..ScriptLimits.MAX_TYPING_DELAY_MS) {
                throw ScriptFileException("Typing delay out of range")
            }

            v
        } ?: defaultTypingDelayMs

        val name = meta["name"]?.takeIf { it.isNotBlank() }
            ?: fallbackName.ifBlank { "Imported script" }

        return ScriptDocument(name, layout, delay, content, version)
    }

    fun fileNameFor(name: String): String {
        val cleaned = name.trim()
            .replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .replace(Regex("\\s+"), "_")
            .trim('_', '.')

        return (cleaned.ifEmpty { "script" }) + "." + EXTENSION
    }

    fun baseName(fileName: String): String {
        val dot = fileName.lastIndexOf('.')
        return (if (dot > 0) fileName.substring(0, dot) else fileName)
            .ifBlank { "Imported script" }
    }
}