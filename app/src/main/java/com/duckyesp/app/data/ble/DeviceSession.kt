package com.duckyesp.app.data.ble

import com.duckyesp.app.domain.error.DuckyException
import com.duckyesp.app.domain.layout.KeyboardLayout
import com.duckyesp.app.domain.protocol.ConfigUpdate
import com.duckyesp.app.domain.protocol.CredentialStore
import com.duckyesp.app.domain.protocol.Crc
import com.duckyesp.app.domain.protocol.DecodeResult
import com.duckyesp.app.domain.protocol.DeviceAuth
import com.duckyesp.app.domain.protocol.DeviceInfo
import com.duckyesp.app.domain.protocol.DeviceStatus
import com.duckyesp.app.domain.protocol.Frame
import com.duckyesp.app.domain.protocol.HostsResponse
import com.duckyesp.app.domain.protocol.FrameCodec
import com.duckyesp.app.domain.protocol.Messages
import com.duckyesp.app.domain.protocol.Opcode
import com.duckyesp.app.domain.protocol.ProtocolConstants
import com.duckyesp.app.domain.protocol.ScriptChunker
import com.duckyesp.app.domain.protocol.StoredCredentials
import com.duckyesp.app.domain.protocol.ValidationResponse
import com.duckyesp.app.domain.script.ScriptErrorCode
import com.duckyesp.app.domain.script.ScriptIssue
import com.duckyesp.app.domain.script.ScriptLimits
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

class DeviceSession(
    private val link: GattConnection,
    private val credentials: CredentialStore,
    private val address: String,
    scope: CoroutineScope,
    private val random: SecureRandom = SecureRandom()
) {
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<Frame>>()
    private val statusFlow = MutableStateFlow<DeviceStatus?>(null)
    private val infoFlow = MutableStateFlow<DeviceInfo?>(null)
    private val problemsFlow = MutableSharedFlow<DuckyException>(extraBufferCapacity = 8)

    val status: StateFlow<DeviceStatus?> = statusFlow
    val info: StateFlow<DeviceInfo?> = infoFlow
    val protocolProblems: SharedFlow<DuckyException> = problemsFlow

    private var sequence = 0
    private var sessionPad: ByteArray? = null
    private var maxScriptBytes: Long = ScriptLimits.MAX_BYTES.toLong()

    private val collector: Job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        link.incoming.collect { handleIncoming(it) }
    }

    private fun handleIncoming(bytes: ByteArray) {
        when (val result = FrameCodec.decode(bytes)) {
            is DecodeResult.Failed -> problemsFlow.tryEmit(DuckyException.MalformedResponse(result.reason.name.lowercase()))
            is DecodeResult.Ok -> {
                val frame = result.frame
                if (frame.opcode == Opcode.STATUS && frame.seq == 0) {
                    try {
                        statusFlow.value = Messages.parseStatus(frame.payload)
                    } catch (e: DuckyException.MalformedResponse) {
                        problemsFlow.tryEmit(e)
                    }
                } else {
                    pending.remove(frame.seq)?.complete(frame)
                }
            }
        }
    }

    fun close() {
        collector.cancel()
        val disconnected = DuckyException.Disconnected()
        pending.values.forEach { it.completeExceptionally(disconnected) }
        pending.clear()
    }

    private fun nextSeq(): Int {
        sequence = if (sequence >= 255) 1 else sequence + 1
        return sequence
    }

    private fun toException(e: com.duckyesp.app.domain.protocol.ErrorPayload): DuckyException = when (e.code) {
        5 -> DuckyException.AuthenticationFailed(e.detail)
        6 -> DuckyException.LockedOut(e.detail)
        else -> DuckyException.DeviceError(e.code, e.opcode, e.detail, e.message)
    }

    suspend fun request(
        opcode: Int,
        payload: ByteArray = ByteArray(0),
        timeoutMs: Long = 2500,
        attempts: Int = 1
    ): Frame {
        var timeout: DuckyException.Timeout? = null
        for (attempt in 1..attempts) {
            val seq = nextSeq()
            val waiter = CompletableDeferred<Frame>()
            pending[seq] = waiter
            try {
                link.write(FrameCodec.encode(Frame(opcode, seq, payload)))
                val frame = withTimeout(timeoutMs) { waiter.await() }
                if (frame.opcode == Opcode.ERROR) throw toException(Messages.parseError(frame.payload))
                return frame
            } catch (e: TimeoutCancellationException) {
                timeout = DuckyException.Timeout("command 0x${opcode.toString(16)}")
            } finally {
                pending.remove(seq)
            }
        }
        throw timeout ?: DuckyException.Timeout("command 0x${opcode.toString(16)}")
    }

    private fun expect(frame: Frame, opcode: Int): Frame {
        if (frame.opcode != opcode) {
            throw DuckyException.MalformedResponse("expected 0x${opcode.toString(16)} but got 0x${frame.opcode.toString(16)}")
        }
        return frame
    }

    suspend fun authenticate(pin: String?) {
        val hello = Messages.parseHello(expect(request(Opcode.HELLO, timeoutMs = 3000, attempts = 2), Opcode.HELLO_RSP).payload)
        if (hello.protocolVersion != ProtocolConstants.PROTOCOL_VERSION) {
            throw DuckyException.MalformedResponse("unsupported protocol version ${hello.protocolVersion}")
        }
        if (hello.lockoutSeconds > 0) throw DuckyException.LockedOut(hello.lockoutSeconds)

        val stored = credentials.load(address)
        val usingStored = pin == null
        val key: ByteArray = when {
            pin != null -> {
                if (!DeviceAuth.isValidPin(pin)) throw DuckyException.PinRequired("Enter the 6-digit PIN shown by the device.")
                withContext(Dispatchers.Default) { DeviceAuth.deriveKey(pin, hello.salt) }
            }
            stored != null && stored.salt.contentEquals(hello.salt) -> stored.key
            else -> throw DuckyException.PinRequired(
                if (stored == null) "Enter the 6-digit pairing PIN printed on the device's serial console."
                else "The device PIN changed. Enter the new PIN."
            )
        }

        val clientNonce = ByteArray(ProtocolConstants.NONCE_BYTES).also { random.nextBytes(it) }
        val mac = DeviceAuth.clientMac(key, hello.serverNonce, clientNonce)
        val reply = try {
            expect(request(Opcode.AUTH, Messages.buildAuth(clientNonce, mac), timeoutMs = 4000), Opcode.AUTH_RSP)
        } catch (e: DuckyException.AuthenticationFailed) {
            if (usingStored) {
                credentials.clear(address)
                throw DuckyException.PinRequired("The saved PIN was rejected. Enter the current PIN.")
            }
            throw e
        }
        if (reply.payload.size != 1 + ProtocolConstants.MAC_BYTES || reply.payload[0].toInt() != 0) {
            throw DuckyException.MalformedResponse("bad authentication reply")
        }
        val proof = reply.payload.copyOfRange(1, reply.payload.size)
        if (!DeviceAuth.verifyProof(DeviceAuth.deviceProof(key, clientNonce, hello.serverNonce), proof)) {
            throw DuckyException.DeviceProofInvalid()
        }
        sessionPad = DeviceAuth.sessionPad(key, hello.serverNonce, clientNonce)
        credentials.save(address, StoredCredentials(hello.salt, key))
    }

    suspend fun getInfo(): DeviceInfo {
        val info = Messages.parseInfo(expect(request(Opcode.GET_INFO, attempts = 2), Opcode.INFO).payload)
        maxScriptBytes = info.maxScriptBytes
        infoFlow.value = info
        return info
    }

    suspend fun getStatus(): DeviceStatus {
        val s = Messages.parseStatus(expect(request(Opcode.GET_STATUS, attempts = 2), Opcode.STATUS).payload)
        statusFlow.value = s
        return s
    }

    suspend fun setConfig(update: ConfigUpdate): DeviceInfo {
        val info = Messages.parseInfo(
            expect(request(Opcode.SET_CONFIG, Messages.buildConfig(update), timeoutMs = 4000), Opcode.INFO).payload
        )
        infoFlow.value = info
        return info
    }

    suspend fun changePin(newPin: String) {
        if (!DeviceAuth.isValidPin(newPin)) throw DuckyException.PinRequired("The PIN must be exactly 6 digits.")
        val pad = sessionPad ?: throw DuckyException.NotConnected()
        val salt = ByteArray(ProtocolConstants.SALT_BYTES).also { random.nextBytes(it) }
        val key = withContext(Dispatchers.Default) { DeviceAuth.deriveKey(newPin, salt) }
        request(Opcode.SET_PIN, Messages.buildSetPin(salt, DeviceAuth.xor(key, pad)), timeoutMs = 4000)
        credentials.save(address, StoredCredentials(salt, key))
    }

    suspend fun uploadScript(
        content: String,
        layout: KeyboardLayout,
        typingDelayMs: Int,
        onProgress: (Float) -> Unit
    ): ValidationResponse {
        val bytes = content.toByteArray(Charsets.UTF_8)
        if (bytes.isEmpty()) throw DuckyException.TransferFailed("the script is empty")
        if (bytes.size > maxScriptBytes) throw DuckyException.TransferFailed("the script is larger than the device limit of $maxScriptBytes bytes")
        onProgress(0f)
        val crc = Crc.crc32(bytes)
        val beginReply = expect(
            request(
                Opcode.SCRIPT_BEGIN,
                Messages.buildBegin(bytes.size, crc, layout, typingDelayMs, ProtocolConstants.MAX_PAYLOAD_BYTES),
                timeoutMs = 3000,
                attempts = 3
            ),
            Opcode.BEGIN_ACK
        )
        val chunkSize = ScriptChunker.chunkSize(link.mtu, Messages.parseBeginAck(beginReply.payload))
        val chunks = ScriptChunker.split(bytes, chunkSize)
        if (chunks.size > 0xFFFF) throw DuckyException.TransferFailed("too many chunks")

        var index = 0
        var stalls = 0
        var endAttempts = 0
        while (true) {
            while (index < chunks.size) {
                val reply = expect(
                    request(Opcode.SCRIPT_CHUNK, Messages.buildChunk(index, chunks[index]), timeoutMs = 1500, attempts = 5),
                    Opcode.CHUNK_ACK
                )
                val ack = Messages.parseChunkAck(reply.payload)
                if (ack.status == 0 && ack.nextExpected == index + 1) {
                    index++
                    stalls = 0
                    onProgress(index.toFloat() / chunks.size)
                } else {
                    if (ack.nextExpected > chunks.size) throw DuckyException.TransferFailed("device acknowledged data that was never sent")
                    if (++stalls > MAX_STALLS) throw DuckyException.TransferFailed("the device keeps rejecting chunk $index")
                    index = ack.nextExpected
                }
            }
            try {
                val end = expect(
                    request(Opcode.SCRIPT_END, Messages.buildEnd(chunks.size), timeoutMs = 5000),
                    Opcode.END_RSP
                )
                val result = Messages.parseValidation(end.payload)
                if (!result.ok) throw DuckyException.InvalidScript(result.issues.map { toIssue(it.line, it.code, it.rawCode) })
                onProgress(1f)
                return result
            } catch (e: DuckyException.DeviceError) {
                if (e.code == INCOMPLETE && ++endAttempts <= MAX_END_ATTEMPTS && e.detail in 0 until chunks.size) {
                    index = e.detail
                    continue
                }
                throw e
            }
        }
    }

    private fun toIssue(line: Int, code: ScriptErrorCode?, rawCode: Int): ScriptIssue {
        val resolved = code ?: ScriptErrorCode.UNKNOWN_COMMAND
        val message = if (code != null) code.title else "Rejected by device (code $rawCode)"
        return ScriptIssue(line, 1, resolved, message)
    }

    suspend fun cancelTransfer() {
        request(Opcode.SCRIPT_CANCEL, timeoutMs = 2000, attempts = 2)
    }

    suspend fun getHosts(): HostsResponse =
        Messages.parseHosts(expect(request(Opcode.GET_HOSTS, timeoutMs = 3000, attempts = 2), Opcode.HOSTS).payload)

    suspend fun kickHost(address: String) {
        request(Opcode.KICK, Messages.buildKick(address), timeoutMs = 3000)
    }

    suspend fun kickAll() {
        request(Opcode.KICK_ALL, timeoutMs = 3000)
    }

    suspend fun start() {
        request(Opcode.START, timeoutMs = 3000)
    }

    suspend fun pause() {
        request(Opcode.PAUSE, timeoutMs = 3000)
    }

    suspend fun resume() {
        request(Opcode.RESUME, timeoutMs = 3000)
    }

    suspend fun stop() {
        request(Opcode.STOP, timeoutMs = 2000, attempts = 3)
    }

    suspend fun abort() {
        request(Opcode.ABORT, timeoutMs = 1500, attempts = 4)
    }

    private companion object {
        const val MAX_STALLS = 5
        const val MAX_END_ATTEMPTS = 3
        const val INCOMPLETE = 11
    }
}
