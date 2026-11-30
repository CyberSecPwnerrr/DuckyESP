package com.duckyesp.app.domain.protocol

import com.duckyesp.app.domain.error.DuckyException
import com.duckyesp.app.domain.exec.ExecState
import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.script.ScriptErrorCode

class HelloResponse(
    val protocolVersion: Int,
    val maxFrame: Int,
    val salt: ByteArray,
    val serverNonce: ByteArray,
    val lockoutSeconds: Int
)

enum class OutputMode(val id: Int) {
    USB(0),
    BLE(1);

    companion object {
        fun fromId(id: Int): OutputMode? = entries.firstOrNull { it.id == id }
    }
}

object DeviceDefaults {
    const val NAME = "DuckyESP"
    const val BLE_NAME = "DuckyESP Keyboard"
    const val MAX_NAME_LENGTH = 20

    fun isValidName(name: String): Boolean =
        name.length in 1..MAX_NAME_LENGTH &&
            name.first() != ' ' && name.last() != ' ' &&
            name.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == ' ' || it == '_' || it == '-' }
}

data class BleHost(val address: String, val connectedSeconds: Long)

data class HostsResponse(val mode: OutputMode, val hosts: List<BleHost>)

data class DeviceInfo(
    val firmwareMajor: Int,
    val firmwareMinor: Int,
    val firmwarePatch: Int,
    val protocolVersion: Int,
    val layout: KeyboardLayout,
    val typingDelayMs: Int,
    val startDelayMs: Int,
    val abortOnError: Boolean,
    val usbReady: Boolean,
    val scriptLoaded: Boolean,
    val stopOnDisconnect: Boolean,
    val connectionBehavior: Int,
    val batteryPercent: Int?,
    val maxScriptBytes: Long,
    val scriptBytes: Long,
    val name: String,
    val outputMode: OutputMode = OutputMode.USB,
    val bleName: String = DeviceDefaults.BLE_NAME
) {
    val firmwareVersion: String get() = "$firmwareMajor.$firmwareMinor.$firmwarePatch"
}

data class DeviceStatus(
    val state: ExecState,
    val errorCode: Int,
    val line: Int,
    val totalLines: Int,
    val elapsedMs: Long,
    val progressPermille: Int,
    val usbReady: Boolean,
    val command: String
) {
    val progress: Float get() = (progressPermille / 1000f).coerceIn(0f, 1f)

    companion object {
        val Empty = DeviceStatus(ExecState.IDLE, 0, 0, 0, 0, 0, false, "")
    }
}

data class ChunkAck(val nextExpected: Int, val status: Int)

data class DeviceIssue(val line: Int, val code: ScriptErrorCode?, val rawCode: Int)

data class ValidationResponse(
    val ok: Boolean,
    val status: Int,
    val lineCount: Int,
    val errorCount: Int,
    val issues: List<DeviceIssue>
)

data class ErrorPayload(val code: Int, val opcode: Int, val detail: Int, val message: String)

data class ConfigUpdate(
    val layout: KeyboardLayout? = null,
    val typingDelayMs: Int? = null,
    val name: String? = null,
    val connectionBehavior: Int? = null,
    val startDelayMs: Int? = null,
    val abortOnError: Boolean? = null,
    val stopOnDisconnect: Boolean? = null,
    val outputMode: OutputMode? = null,
    val bleName: String? = null
)

object ConfigKey {
    const val LAYOUT = 1
    const val TYPING_DELAY = 2
    const val NAME = 3
    const val CONNECTION_BEHAVIOR = 4
    const val START_DELAY = 5
    const val ABORT_ON_ERROR = 6
    const val STOP_ON_DISCONNECT = 7
    const val OUTPUT_MODE = 8
    const val BLE_NAME = 9
}

object Messages {
    fun parseHello(payload: ByteArray): HelloResponse {
        val r = ByteReader(payload)
        val version = r.u8()
        val maxFrame = r.u16()
        val salt = r.bytes(ProtocolConstants.SALT_BYTES)
        val nonce = r.bytes(ProtocolConstants.NONCE_BYTES)
        val lock = r.u16()
        return HelloResponse(version, maxFrame, salt, nonce, lock)
    }

    fun parseInfo(payload: ByteArray): DeviceInfo {
        val r = ByteReader(payload)
        val major = r.u8()
        val minor = r.u8()
        val patch = r.u8()
        val proto = r.u8()
        val layoutId = r.u8()
        val typing = r.u16()
        val start = r.u16()
        val flags = r.u8()
        val conn = r.u8()
        val battery = r.u8()
        val maxScript = r.u32()
        val scriptBytes = r.u32()
        val name = r.str8()
        val mode = if (r.remaining >= 1) OutputMode.fromId(r.u8()) ?: OutputMode.USB else OutputMode.USB
        val bleName = if (r.remaining >= 1) r.str8() else DeviceDefaults.BLE_NAME
        val layout = KeyboardLayout.fromId(layoutId)
            ?: throw DuckyException.MalformedResponse("unknown layout id $layoutId")
        return DeviceInfo(
            firmwareMajor = major,
            firmwareMinor = minor,
            firmwarePatch = patch,
            protocolVersion = proto,
            layout = layout,
            typingDelayMs = typing,
            startDelayMs = start,
            abortOnError = flags and 0x01 != 0,
            usbReady = flags and 0x02 != 0,
            scriptLoaded = flags and 0x04 != 0,
            stopOnDisconnect = flags and 0x08 != 0,
            connectionBehavior = conn,
            batteryPercent = if (battery == 255) null else battery,
            maxScriptBytes = maxScript,
            scriptBytes = scriptBytes,
            name = name,
            outputMode = mode,
            bleName = bleName
        )
    }

    fun parseHosts(payload: ByteArray): HostsResponse {
        val r = ByteReader(payload)
        val mode = OutputMode.fromId(r.u8()) ?: throw DuckyException.MalformedResponse("unknown output mode")
        val count = r.u8()
        val hosts = ArrayList<BleHost>(count)
        repeat(count) {
            val address = formatAddress(r.bytes(ADDRESS_BYTES))
            hosts.add(BleHost(address, r.u32()))
        }
        return HostsResponse(mode, hosts)
    }

    fun formatAddress(bytes: ByteArray): String = bytes.joinToString(":") { "%02X".format(it.toInt() and 0xFF) }

    fun parseAddress(text: String): ByteArray {
        val parts = text.split(":")
        if (parts.size != ADDRESS_BYTES) throw IllegalArgumentException("bad address")
        return ByteArray(ADDRESS_BYTES) { parts[it].toInt(16).toByte() }
    }

    fun buildKick(address: String): ByteArray = parseAddress(address)

    const val ADDRESS_BYTES = 6

    fun parseStatus(payload: ByteArray): DeviceStatus {
        val r = ByteReader(payload)
        val stateId = r.u8()
        val err = r.u8()
        val line = r.u16()
        val total = r.u16()
        val elapsed = r.u32()
        val progress = r.u16()
        val usb = r.u8()
        val cmd = r.str8()
        val state = ExecState.fromId(stateId) ?: throw DuckyException.MalformedResponse("unknown state $stateId")
        return DeviceStatus(state, err, line, total, elapsed, progress, usb != 0, cmd)
    }

    fun parseChunkAck(payload: ByteArray): ChunkAck {
        val r = ByteReader(payload)
        return ChunkAck(r.u16(), r.u8())
    }

    fun parseBeginAck(payload: ByteArray): Int {
        val r = ByteReader(payload)
        val status = r.u8()
        val maxChunk = r.u16()
        if (status != 0) throw DuckyException.DeviceError(status, Opcode.SCRIPT_BEGIN, 0, "")
        return maxChunk
    }

    fun parseValidation(payload: ByteArray): ValidationResponse {
        val r = ByteReader(payload)
        val status = r.u8()
        val lines = r.u16()
        val errors = r.u16()
        val reported = r.u8()
        val issues = ArrayList<DeviceIssue>(reported)
        repeat(reported) {
            val line = r.u16()
            val code = r.u8()
            issues.add(DeviceIssue(line, ScriptErrorCode.fromId(code), code))
        }
        return ValidationResponse(status == 0, status, lines, errors, issues)
    }

    fun parseError(payload: ByteArray): ErrorPayload {
        val r = ByteReader(payload)
        val code = r.u8()
        val opcode = r.u8()
        val detail = r.u16()
        val msg = if (r.remaining > 0) r.str8() else ""
        return ErrorPayload(code, opcode, detail, msg)
    }

    fun buildBegin(totalBytes: Int, crc32: Long, layout: KeyboardLayout, typingDelayMs: Int, chunkSize: Int): ByteArray =
        ByteWriter().u32(totalBytes.toLong()).u32(crc32).u8(layout.id).u16(typingDelayMs).u16(chunkSize).toByteArray()

    fun buildChunk(index: Int, data: ByteArray): ByteArray = ByteWriter().u16(index).bytes(data).toByteArray()

    fun buildEnd(chunkCount: Int): ByteArray = ByteWriter().u16(chunkCount).toByteArray()

    fun buildAuth(clientNonce: ByteArray, mac: ByteArray): ByteArray = ByteWriter().bytes(clientNonce).bytes(mac).toByteArray()

    fun buildSetPin(salt: ByteArray, obfuscatedKey: ByteArray): ByteArray = ByteWriter().bytes(salt).bytes(obfuscatedKey).toByteArray()

    fun buildConfig(update: ConfigUpdate): ByteArray {
        val w = ByteWriter()
        update.layout?.let { w.u8(ConfigKey.LAYOUT).u8(1).u8(it.id) }
        update.typingDelayMs?.let { w.u8(ConfigKey.TYPING_DELAY).u8(2).u16(it) }
        update.name?.let {
            val bytes = it.toByteArray(Charsets.UTF_8)
            w.u8(ConfigKey.NAME).u8(bytes.size).bytes(bytes)
        }
        update.connectionBehavior?.let { w.u8(ConfigKey.CONNECTION_BEHAVIOR).u8(1).u8(it) }
        update.startDelayMs?.let { w.u8(ConfigKey.START_DELAY).u8(2).u16(it) }
        update.abortOnError?.let { w.u8(ConfigKey.ABORT_ON_ERROR).u8(1).u8(if (it) 1 else 0) }
        update.stopOnDisconnect?.let { w.u8(ConfigKey.STOP_ON_DISCONNECT).u8(1).u8(if (it) 1 else 0) }
        update.outputMode?.let { w.u8(ConfigKey.OUTPUT_MODE).u8(1).u8(it.id) }
        update.bleName?.let {
            val bytes = it.toByteArray(Charsets.UTF_8)
            w.u8(ConfigKey.BLE_NAME).u8(bytes.size).bytes(bytes)
        }
        return w.toByteArray()
    }
}

object ScriptChunker {
    fun chunkSize(mtu: Int, deviceMaxChunk: Int): Int {
        val byMtu = mtu - ProtocolConstants.CHUNK_OVERHEAD
        return minOf(deviceMaxChunk, byMtu, ProtocolConstants.MAX_PAYLOAD_BYTES - 2).coerceAtLeast(1)
    }

    fun split(data: ByteArray, chunkSize: Int): List<ByteArray> {
        require(chunkSize > 0) { "chunkSize must be positive" }
        val out = ArrayList<ByteArray>()
        var offset = 0
        while (offset < data.size) {
            val end = minOf(offset + chunkSize, data.size)
            out.add(data.copyOfRange(offset, end))
            offset = end
        }
        return out
    }
}
