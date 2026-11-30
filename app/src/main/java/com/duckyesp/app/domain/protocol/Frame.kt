package com.duckyesp.app.domain.protocol

object Opcode {
    const val HELLO = 0x01
    const val AUTH = 0x02
    const val GET_INFO = 0x03
    const val GET_STATUS = 0x04
    const val SCRIPT_BEGIN = 0x10
    const val SCRIPT_CHUNK = 0x11
    const val SCRIPT_END = 0x12
    const val SCRIPT_CANCEL = 0x13
    const val SCRIPT_VALIDATE = 0x14
    const val START = 0x20
    const val PAUSE = 0x21
    const val RESUME = 0x22
    const val STOP = 0x23
    const val ABORT = 0x24
    const val SET_CONFIG = 0x30
    const val SET_PIN = 0x31
    const val GET_HOSTS = 0x40
    const val KICK = 0x41
    const val KICK_ALL = 0x42
    const val HELLO_RSP = 0x81
    const val AUTH_RSP = 0x82
    const val INFO = 0x83
    const val STATUS = 0x84
    const val HOSTS = 0x85
    const val BEGIN_ACK = 0x90
    const val CHUNK_ACK = 0x91
    const val END_RSP = 0x92
    const val VALIDATE_RSP = 0x94
    const val ACK = 0xFE
    const val ERROR = 0xFF
}

object ProtocolConstants {
    const val MAGIC = 0xD5
    const val VERSION = 0x01
    const val HEADER_SIZE = 6
    const val CRC_SIZE = 2
    const val MAX_FRAME_BYTES = 240
    const val MAX_PAYLOAD_BYTES = MAX_FRAME_BYTES - HEADER_SIZE - CRC_SIZE
    const val PROTOCOL_VERSION = 1
    const val NONCE_BYTES = 16
    const val SALT_BYTES = 16
    const val KEY_BYTES = 32
    const val MAC_BYTES = 32
    const val PIN_ITERATIONS = 10000
    const val MIN_MTU = 64
    const val CHUNK_OVERHEAD = HEADER_SIZE + CRC_SIZE + 2 + 3
}

class Frame(val opcode: Int, val seq: Int, val payload: ByteArray = ByteArray(0)) {
    override fun equals(other: Any?): Boolean =
        other is Frame && other.opcode == opcode && other.seq == seq && other.payload.contentEquals(payload)

    override fun hashCode(): Int = (opcode * 31 + seq) * 31 + payload.contentHashCode()

    override fun toString(): String = "Frame(op=0x${opcode.toString(16)}, seq=$seq, len=${payload.size})"
}

enum class DecodeFailure { TOO_SHORT, BAD_MAGIC, BAD_VERSION, BAD_LENGTH, BAD_CRC }

sealed interface DecodeResult {
    data class Ok(val frame: Frame) : DecodeResult
    data class Failed(val reason: DecodeFailure) : DecodeResult
}

object FrameCodec {
    fun encode(frame: Frame): ByteArray {
        require(frame.payload.size <= ProtocolConstants.MAX_PAYLOAD_BYTES) { "payload too large" }
        require(frame.opcode in 0..0xFF && frame.seq in 0..0xFF) { "opcode/seq out of range" }
        val len = frame.payload.size
        val out = ByteArray(ProtocolConstants.HEADER_SIZE + len + ProtocolConstants.CRC_SIZE)
        out[0] = ProtocolConstants.MAGIC.toByte()
        out[1] = ProtocolConstants.VERSION.toByte()
        out[2] = frame.opcode.toByte()
        out[3] = frame.seq.toByte()
        out[4] = (len and 0xFF).toByte()
        out[5] = ((len shr 8) and 0xFF).toByte()
        System.arraycopy(frame.payload, 0, out, ProtocolConstants.HEADER_SIZE, len)
        val crc = Crc.crc16Ccitt(out, 0, ProtocolConstants.HEADER_SIZE + len)
        out[ProtocolConstants.HEADER_SIZE + len] = (crc and 0xFF).toByte()
        out[ProtocolConstants.HEADER_SIZE + len + 1] = ((crc shr 8) and 0xFF).toByte()
        return out
    }

    fun decode(bytes: ByteArray): DecodeResult {
        if (bytes.size < ProtocolConstants.HEADER_SIZE + ProtocolConstants.CRC_SIZE) {
            return DecodeResult.Failed(DecodeFailure.TOO_SHORT)
        }
        if ((bytes[0].toInt() and 0xFF) != ProtocolConstants.MAGIC) return DecodeResult.Failed(DecodeFailure.BAD_MAGIC)
        if ((bytes[1].toInt() and 0xFF) != ProtocolConstants.VERSION) return DecodeResult.Failed(DecodeFailure.BAD_VERSION)
        val len = (bytes[4].toInt() and 0xFF) or ((bytes[5].toInt() and 0xFF) shl 8)
        if (len > ProtocolConstants.MAX_PAYLOAD_BYTES ||
            bytes.size != ProtocolConstants.HEADER_SIZE + len + ProtocolConstants.CRC_SIZE
        ) {
            return DecodeResult.Failed(DecodeFailure.BAD_LENGTH)
        }
        val crcPos = ProtocolConstants.HEADER_SIZE + len
        val expected = (bytes[crcPos].toInt() and 0xFF) or ((bytes[crcPos + 1].toInt() and 0xFF) shl 8)
        if (Crc.crc16Ccitt(bytes, 0, crcPos) != expected) return DecodeResult.Failed(DecodeFailure.BAD_CRC)
        return DecodeResult.Ok(
            Frame(
                opcode = bytes[2].toInt() and 0xFF,
                seq = bytes[3].toInt() and 0xFF,
                payload = bytes.copyOfRange(ProtocolConstants.HEADER_SIZE, crcPos)
            )
        )
    }
}

class ByteWriter {
    private val out = java.io.ByteArrayOutputStream()

    fun u8(v: Int): ByteWriter {
        out.write(v and 0xFF)
        return this
    }

    fun u16(v: Int): ByteWriter = u8(v).u8(v shr 8)

    fun u32(v: Long): ByteWriter = u16((v and 0xFFFF).toInt()).u16(((v shr 16) and 0xFFFF).toInt())

    fun bytes(b: ByteArray): ByteWriter {
        out.write(b, 0, b.size)
        return this
    }

    fun toByteArray(): ByteArray = out.toByteArray()
}

class ByteReader(private val data: ByteArray) {
    private var pos = 0

    val remaining: Int get() = data.size - pos

    private fun need(n: Int) {
        if (n < 0 || pos + n > data.size) throw com.duckyesp.app.domain.error.DuckyException.MalformedResponse("payload too short")
    }

    fun u8(): Int {
        need(1)
        return data[pos++].toInt() and 0xFF
    }

    fun u16(): Int {
        val lo = u8()
        return lo or (u8() shl 8)
    }

    fun u32(): Long {
        val lo = u16().toLong()
        return lo or (u16().toLong() shl 16)
    }

    fun bytes(n: Int): ByteArray {
        need(n)
        val r = data.copyOfRange(pos, pos + n)
        pos += n
        return r
    }

    fun str8(): String {
        val n = u8()
        return String(bytes(n), Charsets.UTF_8)
    }

    fun rest(): ByteArray = bytes(remaining)
}
