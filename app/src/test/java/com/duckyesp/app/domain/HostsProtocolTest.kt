package com.duckyesp.app.domain

import com.duckyesp.app.domain.error.DuckyException
import com.duckyesp.app.domain.protocol.ByteWriter
import com.duckyesp.app.domain.protocol.ConfigUpdate
import com.duckyesp.app.domain.protocol.DeviceDefaults
import com.duckyesp.app.domain.protocol.Messages
import com.duckyesp.app.domain.protocol.OutputMode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class HostsProtocolTest {
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    private fun infoPayload(extra: ByteArray): ByteArray {
        val name = "DuckyESP".toByteArray()
        return ByteWriter().u8(1).u8(0).u8(0).u8(1).u8(0).u16(10).u16(1000).u8(0x02).u8(0).u8(255)
            .u32(32768).u32(0).u8(name.size).bytes(name).bytes(extra).toByteArray()
    }

    @Test
    fun infoWithoutModeFieldsDefaultsToUsb() {
        val info = Messages.parseInfo(infoPayload(ByteArray(0)))
        assertEquals(OutputMode.USB, info.outputMode)
        assertEquals(DeviceDefaults.BLE_NAME, info.bleName)
    }

    @Test
    fun infoWithModeFieldsIsParsed() {
        val ble = "Lab Keyboard".toByteArray()
        val info = Messages.parseInfo(infoPayload(ByteWriter().u8(1).u8(ble.size).bytes(ble).toByteArray()))
        assertEquals(OutputMode.BLE, info.outputMode)
        assertEquals("Lab Keyboard", info.bleName)
        assertTrue(info.usbReady)
        assertEquals("DuckyESP", info.name)
    }

    @Test
    fun hostsResponseIsParsed() {
        val payload = ByteWriter().u8(1).u8(2)
            .bytes(byteArrayOf(0xAA.toByte(), 0xBB.toByte(), 0xCC.toByte(), 0xDD.toByte(), 0xEE.toByte(), 0x01)).u32(65)
            .bytes(byteArrayOf(1, 2, 3, 4, 5, 6)).u32(3)
            .toByteArray()
        val response = Messages.parseHosts(payload)
        assertEquals(OutputMode.BLE, response.mode)
        assertEquals(2, response.hosts.size)
        assertEquals("AA:BB:CC:DD:EE:01", response.hosts[0].address)
        assertEquals(65L, response.hosts[0].connectedSeconds)
        assertEquals("01:02:03:04:05:06", response.hosts[1].address)
        assertEquals(3L, response.hosts[1].connectedSeconds)
    }

    @Test
    fun emptyHostsResponseIsParsed() {
        val response = Messages.parseHosts(byteArrayOf(0, 0))
        assertEquals(OutputMode.USB, response.mode)
        assertTrue(response.hosts.isEmpty())
    }

    @Test
    fun truncatedHostsResponseIsMalformed() {
        try {
            Messages.parseHosts(byteArrayOf(1, 1, 1, 2, 3))
            fail("expected exception")
        } catch (e: DuckyException.MalformedResponse) {
            assertTrue(e.message!!.contains("Malformed"))
        }
        try {
            Messages.parseHosts(byteArrayOf(9, 0))
            fail("expected exception")
        } catch (e: DuckyException.MalformedResponse) {
            assertTrue(e.message!!.contains("Malformed"))
        }
    }

    @Test
    fun kickPayloadRoundTripsAddress() {
        val payload = Messages.buildKick("AA:BB:CC:DD:EE:01")
        assertEquals("aabbccddee01", hex(payload))
        assertEquals("AA:BB:CC:DD:EE:01", Messages.formatAddress(payload))
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 6), Messages.parseAddress("01:02:03:04:05:06"))
    }

    @Test
    fun badAddressIsRejected() {
        try {
            Messages.buildKick("AA:BB")
            fail("expected exception")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.isNotEmpty())
        }
    }

    @Test
    fun configCarriesModeAndName() {
        val cfg = Messages.buildConfig(ConfigUpdate(outputMode = OutputMode.BLE, bleName = "Lab1"))
        assertEquals("080101" + "09044c616231", hex(cfg))
    }

    @Test
    fun nameValidationMatchesFirmware() {
        assertTrue(DeviceDefaults.isValidName("Conference Room 4"))
        assertTrue(DeviceDefaults.isValidName("a_b-c"))
        assertFalse(DeviceDefaults.isValidName(""))
        assertFalse(DeviceDefaults.isValidName(" lead"))
        assertFalse(DeviceDefaults.isValidName("trail "))
        assertFalse(DeviceDefaults.isValidName("bad!"))
        assertFalse(DeviceDefaults.isValidName("x".repeat(21)))
        assertTrue(DeviceDefaults.isValidName("x".repeat(20)))
    }
}
