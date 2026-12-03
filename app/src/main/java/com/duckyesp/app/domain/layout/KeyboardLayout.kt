package com.duckyesp.app.domain.layout

enum class KeyboardLayout(val id: Int, val label: String, val displayName: String) {
    EN(0, "EN", "English (US)"),
    DE(1, "DE", "German (QWERTZ)"),
    GB(2, "GB", "English (UK)"),
    FR(3, "FR", "French (AZERTY)"),
    ES(4, "ES", "Spanish (ES)"),
    IT(5, "IT", "Italian (IT)");

    companion object {
        fun fromId(id: Int): KeyboardLayout? = entries.firstOrNull { it.id == id }

        fun fromName(name: String): KeyboardLayout? =
            entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
    }
}

object HidModifiers {
    const val LEFT_CTRL = 0x01
    const val LEFT_SHIFT = 0x02
    const val LEFT_ALT = 0x04
    const val LEFT_GUI = 0x08
    const val ALT_GR = 0x40
}

data class KeyStroke(val modifiers: Int, val usage: Int, val dead: Boolean)

object KeyboardLayoutMapper {
    private val tables: Map<KeyboardLayout, Map<Int, KeyStroke>> by lazy {
        mapOf(
            KeyboardLayout.EN to decode(LayoutTables.EN),
            KeyboardLayout.DE to decode(LayoutTables.DE),
            KeyboardLayout.GB to decode(LayoutTables.GB),
            KeyboardLayout.FR to decode(LayoutTables.FR),
            KeyboardLayout.ES to decode(LayoutTables.ES),
            KeyboardLayout.IT to decode(LayoutTables.IT)
        )
    }

    private fun decode(data: String): Map<Int, KeyStroke> {
        val map = HashMap<Int, KeyStroke>()
        for (entry in data.split(';')) {
            if (entry.isEmpty()) continue
            val f = entry.split(',')
            map[f[0].toInt()] = KeyStroke(f[1].toInt(), f[2].toInt(), f[3] == "1")
        }
        return map
    }

    fun lookup(layout: KeyboardLayout, codePoint: Int): KeyStroke? = tables.getValue(layout)[codePoint]

    fun isMappable(layout: KeyboardLayout, codePoint: Int): Boolean = lookup(layout, codePoint) != null

    fun firstUnmappable(layout: KeyboardLayout, text: String): Int? {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (!isMappable(layout, cp)) return i
            i += Character.charCount(cp)
        }
        return null
    }

    fun keystrokesFor(layout: KeyboardLayout, text: String): List<KeyStroke>? {
        val out = ArrayList<KeyStroke>()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val ks = lookup(layout, cp) ?: return null
            out.add(ks)
            if (ks.dead) out.add(KeyStroke(0, 0x2C, false))
            i += Character.charCount(cp)
        }
        return out
    }
}
