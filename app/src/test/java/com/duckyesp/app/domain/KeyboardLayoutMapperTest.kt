package com.duckyesp.app.domain

import com.duckyesp.app.domain.layout.HidModifiers
import com.duckyesp.app.domain.layout.KeyStroke
import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.layout.KeyboardLayoutMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardLayoutMapperTest {
    private fun key(layout: KeyboardLayout, ch: Char): KeyStroke =
        KeyboardLayoutMapper.lookup(layout, ch.code) ?: throw AssertionError("no mapping for '$ch'")

    @Test
    fun usLetters() {
        assertEquals(KeyStroke(0, 0x04, false), key(KeyboardLayout.EN, 'a'))
        assertEquals(KeyStroke(HidModifiers.LEFT_SHIFT, 0x04, false), key(KeyboardLayout.EN, 'A'))
        assertEquals(0x1D, key(KeyboardLayout.EN, 'z').usage)
        assertEquals(0x1C, key(KeyboardLayout.EN, 'y').usage)
    }

    @Test
    fun germanSwapsYAndZ() {
        assertEquals(0x1C, key(KeyboardLayout.DE, 'z').usage)
        assertEquals(0x1D, key(KeyboardLayout.DE, 'y').usage)
    }

    @Test
    fun usSymbols() {
        assertEquals(KeyStroke(HidModifiers.LEFT_SHIFT, 0x1F, false), key(KeyboardLayout.EN, '@'))
        assertEquals(0x2D, key(KeyboardLayout.EN, '-').usage)
        assertEquals(KeyStroke(0, 0x31, false), key(KeyboardLayout.EN, '\\'))
        assertEquals(0x28, key(KeyboardLayout.EN, '\n').usage)
        assertEquals(0x2B, key(KeyboardLayout.EN, '\t').usage)
    }

    @Test
    fun germanSymbols() {
        assertEquals(KeyStroke(HidModifiers.ALT_GR, 0x14, false), key(KeyboardLayout.DE, '@'))
        assertEquals(KeyStroke(HidModifiers.LEFT_SHIFT, 0x1F, false), key(KeyboardLayout.DE, '"'))
        assertEquals(KeyStroke(HidModifiers.LEFT_SHIFT, 0x24, false), key(KeyboardLayout.DE, '/'))
        assertEquals(KeyStroke(HidModifiers.ALT_GR, 0x2D, false), key(KeyboardLayout.DE, '\\'))
        assertEquals(KeyStroke(HidModifiers.ALT_GR, 0x64, false), key(KeyboardLayout.DE, '|'))
        assertEquals(KeyStroke(0, 0x32, false), key(KeyboardLayout.DE, '#'))
        assertEquals(KeyStroke(0, 0x38, false), key(KeyboardLayout.DE, '-'))
        assertEquals(KeyStroke(0, 0x2F, false), key(KeyboardLayout.DE, 'ü'))
        assertEquals(KeyStroke(0, 0x2D, false), key(KeyboardLayout.DE, 'ß'))
        assertEquals(HidModifiers.ALT_GR, key(KeyboardLayout.DE, '€').modifiers)
        assertTrue(key(KeyboardLayout.DE, '^').dead)
        assertTrue(key(KeyboardLayout.DE, '`').dead)
        assertFalse(key(KeyboardLayout.DE, 'a').dead)
    }

    @Test
    fun unmappable() {
        assertNull(KeyboardLayoutMapper.lookup(KeyboardLayout.EN, 0x00FC))
        assertNull(KeyboardLayoutMapper.lookup(KeyboardLayout.EN, 0x20AC))
        assertNull(KeyboardLayoutMapper.lookup(KeyboardLayout.DE, 0x1F600))
        assertEquals(2, KeyboardLayoutMapper.firstUnmappable(KeyboardLayout.EN, "abüd"))
        assertNull(KeyboardLayoutMapper.firstUnmappable(KeyboardLayout.DE, "abüd"))
    }

    @Test
    fun keystrokesAppendSpaceAfterDeadKeys() {
        val strokes = KeyboardLayoutMapper.keystrokesFor(KeyboardLayout.DE, "^")
        assertNotNull(strokes)
        assertEquals(2, strokes!!.size)
        assertEquals(0x35, strokes[0].usage)
        assertEquals(0x2C, strokes[1].usage)
        assertNull(KeyboardLayoutMapper.keystrokesFor(KeyboardLayout.EN, "ü"))
    }

    @Test
    fun everyAsciiPrintableMapsOnBothLayouts() {
        for (cp in 0x20..0x7E) {
            val missingEn = KeyboardLayoutMapper.lookup(KeyboardLayout.EN, cp) == null
            val missingDe = KeyboardLayoutMapper.lookup(KeyboardLayout.DE, cp) == null
            assertFalse("EN missing ${cp.toChar()}", missingEn)
            assertFalse("DE missing ${cp.toChar()}", missingDe)
        }
    }

    @Test
    fun layoutIdsAreStable() {
        assertEquals(KeyboardLayout.EN, KeyboardLayout.fromId(0))
        assertEquals(KeyboardLayout.DE, KeyboardLayout.fromId(1))
        assertNull(KeyboardLayout.fromId(2))
        assertEquals(KeyboardLayout.DE, KeyboardLayout.fromName(" de "))
    }
}
