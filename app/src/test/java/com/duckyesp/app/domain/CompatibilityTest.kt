package com.duckyesp.app.domain

import com.duckyesp.app.domain.firmware.FirmwareRelease
import com.duckyesp.app.domain.firmware.FirmwareUpdateState
import com.duckyesp.app.domain.firmware.FirmwareVersion
import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.script.DeviceCapabilities
import com.duckyesp.app.domain.script.ScriptCompatibility
import com.duckyesp.app.domain.script.ScriptParser
import com.duckyesp.app.domain.script.Severity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompatibilityTest {
    private fun check(script: String, device: DeviceCapabilities?, phone: Boolean = false) =
        ScriptCompatibility.check(ScriptParser.parse(script, KeyboardLayout.EN), script.length, device, phone)

    private val old = DeviceCapabilities(FirmwareVersion(1, 0, 0), 32768)
    private val current = DeviceCapabilities(FirmwareVersion(1, 1, 0), 32768)
    private val loop = "VAR \$i = 0\nWHILE \$i < 2\nENTER\n\$i = \$i + 1\nEND_WHILE\n"

    @Test
    fun versionsParseAndCompare() {
        assertEquals(FirmwareVersion(1, 2, 3), FirmwareVersion.parse("v1.2.3"))
        assertEquals(FirmwareVersion(2, 0, 0), FirmwareVersion.parse("firmware-2.0"))
        assertEquals(FirmwareVersion(1, 10, 0), FirmwareVersion.parse("Release 1.10.0-beta"))
        assertNull(FirmwareVersion.parse("latest"))
        assertTrue(FirmwareVersion(1, 10, 0) > FirmwareVersion(1, 9, 9))
        assertTrue(FirmwareVersion(2, 0, 0) > FirmwareVersion(1, 99, 99))
        assertEquals("1.1.0", FirmwareVersion(1, 1, 0).toString())
    }

    @Test
    fun updateBannerLogic() {
        val release = FirmwareRelease(FirmwareVersion(1, 2, 0), "v1.2.0", "1.2.0", "https://example.com")
        val state = FirmwareUpdateState(installed = FirmwareVersion(1, 1, 0), latest = release)
        assertTrue(state.showBanner)
        assertFalse(state.copy(dismissedVersion = "1.2.0").showBanner)
        assertTrue(state.copy(dismissedVersion = "1.1.5").showBanner)
        assertFalse(state.copy(installed = FirmwareVersion(1, 2, 0)).showBanner)
        assertFalse(state.copy(installed = FirmwareVersion(1, 3, 0)).showBanner)
        assertFalse(state.copy(installed = null).showBanner)
        assertFalse(state.copy(latest = null).showBanner)
    }

    @Test
    fun oldFirmwareBlocksControlFlow() {
        val report = check(loop, old)
        assertTrue(report.blocked)
        assertEquals(1, report.findings.first().line)
        assertFalse(check(loop, current).blocked)
        assertFalse(check("STRING a\nENTER\n", old).blocked)
    }

    @Test
    fun withoutDeviceControlFlowIsInformational() {
        val report = check(loop, null)
        assertFalse(report.blocked)
        assertEquals(Severity.INFO, report.findings.single().severity)
    }

    @Test
    fun delayExpressionCountsAsAdvanced() {
        assertTrue(check("VAR \$a = 5\nDELAY \$a\n", old).blocked)
        assertTrue(check("STRING a\nREPEAT (1+1)\n", old).blocked)
    }

    @Test
    fun oversizedScriptBlocks() {
        val tiny = DeviceCapabilities(FirmwareVersion(1, 1, 0), 4)
        assertTrue(check("STRING hello\n", tiny).blocked)
    }

    @Test
    fun infiniteLoopWarns() {
        val report = check("WHILE TRUE\nENTER\nEND_WHILE\n", current)
        assertFalse(report.blocked)
        assertEquals(1, report.warnings)
        assertEquals(1, check("WHILE 1\nENTER\nEND_WHILE\n", current).warnings)
        assertEquals(0, check(loop, current).warnings)
    }

    @Test
    fun phoneShortcutWarnings() {
        assertEquals(1, check("GUI r\n", current, phone = true).warnings)
        assertEquals(1, check("CTRL ALT DELETE\n", current, phone = true).warnings)
        assertEquals(1, check("ALT TAB\n", current, phone = true).warnings)
        assertEquals(0, check("GUI r\n", current, phone = false).warnings)
        assertEquals(0, check("CTRL c\nENTER\nGUI\n", current, phone = true).warnings)
    }
}
