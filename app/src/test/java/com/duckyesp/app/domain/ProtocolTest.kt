package com.duckyesp.app.domain

import com.duckyesp.app.domain.error.DuckyException
import com.duckyesp.app.domain.exec.ExecState
import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.protocol.ByteWriter
import com.duckyesp.app.domain.protocol.ConfigUpdate
import com.duckyesp.app.domain.protocol.Crc
import com.duckyesp.app.domain.protocol.DecodeFailure
import com.duckyesp.app.domain.protocol.DecodeResult
import com.duckyesp.app.domain.protocol.DeviceAuth
import com.duckyesp.app.domain.protocol.Frame
import com.duckyesp.app.domain.protocol.FrameCodec
import com.duckyesp.app.domain.protocol.Messages
import com.duckyesp.app.domain.protocol.Opcode
import com.duckyesp.app.domain.protocol.ProtocolConstants
import com.duckyesp.app.domain.protocol.ScriptChunker
import com.duckyesp.app.domain.script.ScriptErrorCode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ProtocolTest {
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    @Test
    fun crcVectors() {
        val data = "123456789".toByteArray()
        assertEquals(0x29B1, Crc.crc16Ccitt(data))
        assertEquals(0xCBF43926L, Crc.crc32(data))
    }

    @Test
    fun goldenFrameMatchesFirmwareEncoding() {
        val encoded = FrameCodec.encode(Frame(Opcode.GET_INFO, 7, byteArrayOf(1, 2, 3)))
        assertEquals("d50103070300010203d804", hex(encoded))
        val decoded = FrameCodec.decode(encoded) as DecodeResult.Ok
        assertEquals(Frame(Opcode.GET_INFO, 7, byteArrayOf(1, 2, 3)), decoded.frame)
    }

    @Test
    fun decodeRejectsCorruptedPackets() {
        val good = FrameCodec.encode(Frame(Opcode.START, 1, byteArrayOf(9, 9)))
        fun failure(b: ByteArray) = (FrameCodec.decode(b) as DecodeResult.Failed).reason

        val badCrc = good.copyOf().also { it[it.size - 3] = (it[it.size - 3].toInt() xor 1).toByte() }
        assertEquals(DecodeFailure.BAD_CRC, failure(badCrc))
        assertEquals(DecodeFailure.BAD_LENGTH, failure(good.copyOf(good.size - 1)))
        assertEquals(DecodeFailure.TOO_SHORT, failure(good.copyOf(4)))
        assertEquals(DecodeFailure.BAD_MAGIC, failure(good.copyOf().also { it[0] = 0 }))
        assertEquals(DecodeFailure.BAD_VERSION, failure(good.copyOf().also { it[1] = 9 }))
        val longLen = good.copyOf().also { it[4] = 0xFF.toByte(); it[5] = 0x7F }
        assertEquals(DecodeFailure.BAD_LENGTH, failure(longLen))
    }

    @Test
    fun encodeRejectsOversizedPayload() {
        try {
            FrameCodec.encode(Frame(Opcode.ACK, 1, ByteArray(ProtocolConstants.MAX_PAYLOAD_BYTES + 1)))
            fail("expected failure")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun authPrimitivesMatchFirmwareVectors() {
        assertEquals(
            "ae4d0c95af6b46d32d0adff928f06dd02a303f8ef3c251dfd6e2d85a95474c43",
            hex(DeviceAuth.pbkdf2("password".toByteArray(), "salt".toByteArray(), 2, 32))
        )
        assertEquals(
            "f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8",
            hex(DeviceAuth.hmacSha256("key".toByteArray(), "The quick brown fox jumps over the lazy dog".toByteArray()))
        )
        val salt = ByteArray(16) { it.toByte() }
        assertEquals(
            "a9660861d611d46a191971eccf0cc895ee7cd58091c1973ee6d60a5c4f304219",
            hex(DeviceAuth.deriveKey("123456", salt))
        )
    }

    @Test
    fun handshakeMacsAreDirectional() {
        val key = ByteArray(32) { 1 }
        val a = ByteArray(16) { 2 }
        val b = ByteArray(16) { 3 }
        assertFalse(DeviceAuth.clientMac(key, a, b).contentEquals(DeviceAuth.deviceProof(key, a, b)))
        assertFalse(DeviceAuth.clientMac(key, a, b).contentEquals(DeviceAuth.clientMac(key, b, a)))
        assertTrue(DeviceAuth.verifyProof(DeviceAuth.deviceProof(key, a, b), DeviceAuth.deviceProof(key, a, b)))
        val pad = DeviceAuth.sessionPad(key, a, b)
        val newKey = ByteArray(32) { (it * 3).toByte() }
        assertArrayEquals(newKey, DeviceAuth.xor(DeviceAuth.xor(newKey, pad), pad))
        assertTrue(DeviceAuth.isValidPin("012345"))
        assertFalse(DeviceAuth.isValidPin("12345"))
        assertFalse(DeviceAuth.isValidPin("12a456"))
    }

    @Test
    fun parsesStatus() {
        val cmd = "STRING [5 chars]".toByteArray()
        val payload = ByteWriter().u8(2).u8(0).u16(3).u16(10).u32(12345).u16(250).u8(1).u8(cmd.size).bytes(cmd).toByteArray()
        val s = Messages.parseStatus(payload)
        assertEquals(ExecState.RUNNING, s.state)
        assertEquals(3, s.line)
        assertEquals(10, s.totalLines)
        assertEquals(12345L, s.elapsedMs)
        assertEquals(0.25f, s.progress, 0.0001f)
        assertTrue(s.usbReady)
        assertEquals("STRING [5 chars]", s.command)
    }

    @Test
    fun parsesInfo() {
        val name = "DuckyESP".toByteArray()
        val payload = ByteWriter().u8(1).u8(2).u8(3).u8(1).u8(1).u16(10).u16(1000).u8(0x07).u8(0).u8(255)
            .u32(32768).u32(0).u8(name.size).bytes(name).toByteArray()
        val info = Messages.parseInfo(payload)
        assertEquals("1.2.3", info.firmwareVersion)
        assertEquals(KeyboardLayout.DE, info.layout)
        assertEquals(10, info.typingDelayMs)
        assertEquals(1000, info.startDelayMs)
        assertTrue(info.abortOnError)
        assertTrue(info.usbReady)
        assertTrue(info.scriptLoaded)
        assertFalse(info.stopOnDisconnect)
        assertNull(info.batteryPercent)
        assertEquals(32768L, info.maxScriptBytes)
        assertEquals("DuckyESP", info.name)
    }

    @Test
    fun truncatedPayloadsAreReportedAsMalformed() {
        try {
            Messages.parseStatus(byteArrayOf(2, 0, 1))
            fail("expected exception")
        } catch (e: DuckyException.MalformedResponse) {
            assertTrue(e.message!!.contains("Malformed"))
        }
        try {
            Messages.parseStatus(ByteWriter().u8(99).u8(0).u16(0).u16(0).u32(0).u16(0).u8(0).u8(0).toByteArray())
            fail("expected exception")
        } catch (_: DuckyException.MalformedResponse) {
        }
    }

    @Test
    fun parsesValidationAndErrors() {
        val v = Messages.parseValidation(ByteWriter().u8(13).u16(6).u16(2).u8(2).u16(2).u8(1).u16(5).u8(4).toByteArray())
        assertFalse(v.ok)
        assertEquals(2, v.errorCount)
        assertEquals(ScriptErrorCode.UNKNOWN_COMMAND, v.issues[0].code)
        assertEquals(5, v.issues[1].line)
        val msg = "script too large".toByteArray()
        val e = Messages.parseError(ByteWriter().u8(9).u8(0x10).u16(0).u8(msg.size).bytes(msg).toByteArray())
        assertEquals(9, e.code)
        assertEquals("script too large", e.message)
    }

    @Test
    fun parsesChunkAckAndBeginAck() {
        val ack = Messages.parseChunkAck(ByteWriter().u16(5).u8(10).toByteArray())
        assertEquals(5, ack.nextExpected)
        assertEquals(10, ack.status)
        assertEquals(200, Messages.parseBeginAck(ByteWriter().u8(0).u16(200).toByteArray()))
    }

    @Test
    fun buildsPayloads() {
        val begin = Messages.buildBegin(300, 0xCBF43926L, KeyboardLayout.DE, 25, 200)
        assertEquals("2c010000" + "2639f4cb" + "01" + "1900" + "c800", hex(begin))
        assertEquals("0300aabb", hex(Messages.buildChunk(3, byteArrayOf(0xAA.toByte(), 0xBB.toByte()))))
        assertEquals("0500", hex(Messages.buildEnd(5)))
        val cfg = Messages.buildConfig(ConfigUpdate(layout = KeyboardLayout.DE, typingDelayMs = 25, name = "Duck", abortOnError = true))
        assertEquals("010101" + "02021900" + "03044475636b" + "060101", hex(cfg))
    }

    @Test
    fun chunkingCoversAllBytesInOrder() {
        val data = ByteArray(1000) { it.toByte() }
        val size = ScriptChunker.chunkSize(247, 200)
        assertEquals(200, size)
        val chunks = ScriptChunker.split(data, size)
        assertEquals(5, chunks.size)
        assertArrayEquals(data, chunks.fold(ByteArray(0)) { acc, c -> acc + c })
        assertEquals(1, ScriptChunker.split(ByteArray(1), 200).size)
        assertTrue(ScriptChunker.split(ByteArray(0), 200).isEmpty())
        assertTrue(ScriptChunker.chunkSize(64, 200) <= 64 - 3)
        val frame = FrameCodec.encode(Frame(Opcode.SCRIPT_CHUNK, 1, Messages.buildChunk(0, ByteArray(ScriptChunker.chunkSize(100, 200)))))
        assertTrue(frame.size <= 100 - 3)
    }
}
