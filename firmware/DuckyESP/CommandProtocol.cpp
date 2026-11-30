#include "CommandProtocol.h"

#include <string.h>

#include "Crypto.h"

namespace duckyesp {

namespace {

constexpr uint8_t kLabelClient = 'C';
constexpr uint8_t kLabelServer = 'S';
constexpr uint8_t kLabelPad = 'P';

void macOver(const uint8_t* key, uint8_t label, const uint8_t* first, const uint8_t* second, uint8_t out[kSha256Size]) {
    const uint8_t* parts[3] = {&label, first, second};
    size_t lens[3] = {1, kNonceBytes, kNonceBytes};
    hmacSha256Parts(key, kKeyBytes, parts, lens, 3, out);
}

}

CommandProtocol::CommandProtocol(DeviceStateManager& device)
    : dev_(device),
      nonceValid_(false),
      authFailures_(0),
      lockoutActive_(false),
      lockoutUntil_(0),
      lastPushedState_(ExecState::Idle),
      lastPushMs_(0),
      pushPending_(false) {
    memset(serverNonce_, 0, sizeof(serverNonce_));
    memset(sessionPad_, 0, sizeof(sessionPad_));
}

const char* CommandProtocol::errorMessage(uint8_t code) {
    switch (code) {
        case ERR_MALFORMED: return "malformed packet";
        case ERR_BAD_CRC: return "crc mismatch";
        case ERR_UNKNOWN_OPCODE: return "unknown opcode";
        case ERR_NOT_AUTHENTICATED: return "not authenticated";
        case ERR_AUTH_FAILED: return "authentication failed";
        case ERR_LOCKED_OUT: return "too many attempts";
        case ERR_BAD_STATE: return "invalid state";
        case ERR_NO_SCRIPT: return "no script loaded";
        case ERR_TOO_LARGE: return "script too large";
        case ERR_OUT_OF_ORDER: return "chunk out of order";
        case ERR_INCOMPLETE: return "transfer incomplete";
        case ERR_CHECKSUM_MISMATCH: return "script checksum mismatch";
        case ERR_VALIDATION_FAILED: return "script validation failed";
        case ERR_INVALID_PARAM: return "invalid parameter";
        case ERR_USB_NOT_READY: return "usb host not ready";
        case ERR_EXEC_FAILED: return "execution failed";
        case ERR_ABORTED: return "aborted";
        case ERR_BUSY: return "busy";
        default: return "internal error";
    }
}

void CommandProtocol::sendFrame(Responder& out, uint8_t opcode, uint8_t seq, const uint8_t* payload, size_t len) {
    uint8_t buf[kMaxFrameBytes];
    size_t n = encodeFrame(opcode, seq, payload, len, buf, sizeof(buf));
    if (n > 0) {
        out.send(buf, n);
    }
}

void CommandProtocol::sendAck(Responder& out, uint8_t seq, uint8_t opcode) {
    uint8_t p[2] = {opcode, 0};
    sendFrame(out, OP_ACK, seq, p, sizeof(p));
}

void CommandProtocol::sendError(Responder& out, uint8_t seq, uint8_t code, uint8_t opcode, uint16_t detail) {
    uint8_t buf[64];
    PayloadWriter w(buf, sizeof(buf));
    const char* msg = errorMessage(code);
    w.u8(code);
    w.u8(opcode);
    w.u16(detail);
    w.str8(msg, strlen(msg));
    sendFrame(out, OP_ERROR, seq, buf, w.size());
}

bool CommandProtocol::lockedOut(uint32_t now, uint16_t& remainingSeconds) const {
    remainingSeconds = 0;
    if (!lockoutActive_) {
        return false;
    }
    int32_t remaining = static_cast<int32_t>(lockoutUntil_ - now);
    if (remaining <= 0) {
        return false;
    }
    remainingSeconds = static_cast<uint16_t>((remaining + 999) / 1000);
    return true;
}

void CommandProtocol::onConnected() {
    dev_.setAuthenticated(false);
    nonceValid_ = false;
    pushPending_ = false;
}

void CommandProtocol::onDisconnected(uint32_t now) {
    dev_.setAuthenticated(false);
    nonceValid_ = false;
    memset(sessionPad_, 0, sizeof(sessionPad_));
    if (dev_.script().transferActive()) {
        dev_.script().cancel();
        dev_.machine().apply(ExecEvent::TransferFailed);
    }
    ExecState s = dev_.machine().state();
    if (dev_.config().stopOnDisconnect && (s == ExecState::Running || s == ExecState::Paused)) {
        dev_.executor().stop(now);
    }
}

void CommandProtocol::onFrame(const uint8_t* data, size_t len, uint32_t now, Responder& out) {
    FrameView f;
    DecodeResult r = decodeFrame(data, len, f);
    if (r != DecodeResult::Ok) {
        uint8_t code = r == DecodeResult::BadCrc ? ERR_BAD_CRC : ERR_MALFORMED;
        sendError(out, 0, code, 0, 0);
        return;
    }
    if (f.opcode == OP_HELLO) {
        handleHello(f, now, out);
        return;
    }
    if (f.opcode == OP_AUTH) {
        handleAuth(f, now, out);
        return;
    }
    if (!dev_.authenticated()) {
        sendError(out, f.seq, ERR_NOT_AUTHENTICATED, f.opcode, 0);
        return;
    }
    switch (f.opcode) {
        case OP_GET_INFO:
            sendInfo(out, f.seq);
            break;
        case OP_GET_STATUS:
            sendStatus(out, f.seq, now);
            break;
        case OP_SCRIPT_BEGIN:
            handleScriptBegin(f, out);
            break;
        case OP_SCRIPT_CHUNK:
            handleScriptChunk(f, out);
            break;
        case OP_SCRIPT_END:
            handleScriptEnd(f, out);
            break;
        case OP_SCRIPT_CANCEL:
            handleScriptCancel(f, out);
            break;
        case OP_SCRIPT_VALIDATE:
            handleValidate(f, out);
            break;
        case OP_START:
            handleStart(f, now, out);
            break;
        case OP_PAUSE:
            if (dev_.executor().pause(now)) {
                sendAck(out, f.seq, f.opcode);
                pushPending_ = true;
            } else {
                sendError(out, f.seq, ERR_BAD_STATE, f.opcode, static_cast<uint16_t>(dev_.machine().state()));
            }
            break;
        case OP_RESUME:
            if (dev_.executor().resume(now)) {
                sendAck(out, f.seq, f.opcode);
                pushPending_ = true;
            } else {
                sendError(out, f.seq, ERR_BAD_STATE, f.opcode, static_cast<uint16_t>(dev_.machine().state()));
            }
            break;
        case OP_STOP:
            dev_.executor().stop(now);
            sendAck(out, f.seq, f.opcode);
            pushPending_ = true;
            break;
        case OP_ABORT:
            dev_.abortFromLink();
            dev_.executor().abort(now);
            sendAck(out, f.seq, f.opcode);
            pushPending_ = true;
            break;
        case OP_SET_CONFIG:
            handleSetConfig(f, out);
            break;
        case OP_SET_PIN:
            handleSetPin(f, out);
            break;
        case OP_GET_HOSTS:
            handleGetHosts(f, out);
            break;
        case OP_KICK:
            handleKick(f, out);
            break;
        case OP_KICK_ALL:
            handleKickAll(f, out);
            break;
        default:
            sendError(out, f.seq, ERR_UNKNOWN_OPCODE, f.opcode, 0);
            break;
    }
}

void CommandProtocol::handleHello(const FrameView& f, uint32_t now, Responder& out) {
    if (f.payloadLen != 0) {
        sendError(out, f.seq, ERR_MALFORMED, f.opcode, 0);
        return;
    }
    dev_.platform().randomBytes(serverNonce_, kNonceBytes);
    nonceValid_ = true;
    uint16_t lockSeconds = 0;
    lockedOut(now, lockSeconds);
    uint8_t buf[64];
    PayloadWriter w(buf, sizeof(buf));
    w.u8(kProtocolVersion);
    w.u16(static_cast<uint16_t>(kMaxFrameBytes));
    w.bytes(dev_.credentials().salt, kSaltBytes);
    w.bytes(serverNonce_, kNonceBytes);
    w.u16(lockSeconds);
    sendFrame(out, OP_HELLO_RSP, f.seq, buf, w.size());
}

void CommandProtocol::handleAuth(const FrameView& f, uint32_t now, Responder& out) {
    uint16_t lockSeconds = 0;
    if (lockedOut(now, lockSeconds)) {
        nonceValid_ = false;
        sendError(out, f.seq, ERR_LOCKED_OUT, f.opcode, lockSeconds);
        return;
    }
    if (f.payloadLen != kNonceBytes + kSha256Size) {
        sendError(out, f.seq, ERR_MALFORMED, f.opcode, 0);
        return;
    }
    if (!nonceValid_ || !dev_.credentials().valid) {
        sendError(out, f.seq, ERR_BAD_STATE, f.opcode, 0);
        return;
    }
    nonceValid_ = false;
    const uint8_t* clientNonce = f.payload;
    const uint8_t* clientMac = f.payload + kNonceBytes;
    uint8_t expected[kSha256Size];
    macOver(dev_.credentials().key, kLabelClient, serverNonce_, clientNonce, expected);
    if (!constantTimeEqual(expected, clientMac, kSha256Size)) {
        authFailures_++;
        uint16_t remaining = static_cast<uint16_t>(kMaxAuthFailures > authFailures_ ? kMaxAuthFailures - authFailures_ : 0);
        if (authFailures_ >= kMaxAuthFailures) {
            authFailures_ = 0;
            lockoutActive_ = true;
            lockoutUntil_ = now + kLockoutMs;
            remaining = 0;
        }
        dev_.setAuthenticated(false);
        sendError(out, f.seq, ERR_AUTH_FAILED, f.opcode, remaining);
        return;
    }
    authFailures_ = 0;
    lockoutActive_ = false;
    uint8_t proof[kSha256Size];
    macOver(dev_.credentials().key, kLabelServer, clientNonce, serverNonce_, proof);
    macOver(dev_.credentials().key, kLabelPad, serverNonce_, clientNonce, sessionPad_);
    dev_.setAuthenticated(true);
    uint8_t buf[1 + kSha256Size];
    PayloadWriter w(buf, sizeof(buf));
    w.u8(0);
    w.bytes(proof, kSha256Size);
    sendFrame(out, OP_AUTH_RSP, f.seq, buf, w.size());
    pushPending_ = true;
}

void CommandProtocol::sendInfo(Responder& out, uint8_t seq) {
    uint8_t buf[96];
    PayloadWriter w(buf, sizeof(buf));
    const DeviceConfig& c = dev_.config();
    uint8_t flags = 0;
    if (c.abortOnError) flags |= 0x01;
    if (dev_.platform().usbReady()) flags |= 0x02;
    if (dev_.script().loaded()) flags |= 0x04;
    if (c.stopOnDisconnect) flags |= 0x08;
    w.u8(kFirmwareMajor);
    w.u8(kFirmwareMinor);
    w.u8(kFirmwarePatch);
    w.u8(kProtocolVersion);
    w.u8(c.layout);
    w.u16(c.typingDelayMs);
    w.u16(c.startDelayMs);
    w.u8(flags);
    w.u8(c.connectionBehavior);
    w.u8(dev_.platform().batteryPercent());
    w.u32(static_cast<uint32_t>(kMaxScriptBytes));
    w.u32(static_cast<uint32_t>(dev_.script().loaded() ? dev_.script().size() : 0));
    w.str8(c.name, strlen(c.name));
    w.u8(c.outputMode);
    w.str8(c.bleName, strlen(c.bleName));
    sendFrame(out, OP_INFO, seq, buf, w.size());
}

void CommandProtocol::sendStatus(Responder& out, uint8_t seq, uint32_t now) {
    uint8_t buf[64];
    PayloadWriter w(buf, sizeof(buf));
    ScriptExecutor& ex = dev_.executor();
    const char* preview = ex.preview();
    size_t previewLen = strlen(preview);
    w.u8(static_cast<uint8_t>(dev_.machine().state()));
    w.u8(ex.lastError());
    w.u16(ex.currentLine());
    w.u16(ex.totalLines());
    w.u32(ex.elapsedMs(now));
    w.u16(ex.progressPermille());
    w.u8(dev_.platform().usbReady() ? 1 : 0);
    w.str8(preview, previewLen);
    sendFrame(out, OP_STATUS, seq, buf, w.size());
}

void CommandProtocol::handleScriptBegin(const FrameView& f, Responder& out) {
    ExecState s = dev_.machine().state();
    if (s == ExecState::Running || s == ExecState::Paused) {
        sendError(out, f.seq, ERR_BAD_STATE, f.opcode, static_cast<uint16_t>(s));
        return;
    }
    PayloadReader r(f.payload, f.payloadLen);
    uint32_t total = r.u32();
    uint32_t crc = r.u32();
    uint8_t layout = r.u8();
    uint16_t delay = r.u16();
    r.u16();
    if (!r.ok() || r.remaining() != 0) {
        sendError(out, f.seq, ERR_MALFORMED, f.opcode, 0);
        return;
    }
    dev_.executor().unload();
    dev_.machine().apply(ExecEvent::BeginTransfer);
    ErrorCode e = dev_.script().begin(total, crc, layout, delay);
    if (e != ERR_NONE) {
        dev_.machine().apply(ExecEvent::TransferFailed);
        sendError(out, f.seq, e, f.opcode, 0);
        pushPending_ = true;
        return;
    }
    uint8_t buf[3];
    PayloadWriter w(buf, sizeof(buf));
    w.u8(0);
    w.u16(static_cast<uint16_t>(kMaxChunkBytes));
    sendFrame(out, OP_BEGIN_ACK, f.seq, buf, w.size());
    pushPending_ = true;
}

void CommandProtocol::handleScriptChunk(const FrameView& f, Responder& out) {
    if (!dev_.script().transferActive()) {
        sendError(out, f.seq, ERR_BAD_STATE, f.opcode, static_cast<uint16_t>(dev_.machine().state()));
        return;
    }
    PayloadReader r(f.payload, f.payloadLen);
    uint16_t index = r.u16();
    size_t dataLen = r.remaining();
    const uint8_t* data = r.bytes(dataLen);
    if (!r.ok() || dataLen == 0) {
        sendError(out, f.seq, ERR_MALFORMED, f.opcode, 0);
        return;
    }
    uint16_t next = 0;
    ErrorCode e = dev_.script().chunk(index, data, dataLen, next);
    if (e == ERR_NONE || e == ERR_OUT_OF_ORDER) {
        uint8_t buf[3];
        PayloadWriter w(buf, sizeof(buf));
        w.u16(next);
        w.u8(e);
        sendFrame(out, OP_CHUNK_ACK, f.seq, buf, w.size());
        return;
    }
    if (e == ERR_TOO_LARGE) {
        dev_.script().cancel();
        dev_.machine().apply(ExecEvent::TransferFailed);
        pushPending_ = true;
    }
    sendError(out, f.seq, e, f.opcode, next);
}

void CommandProtocol::sendValidationResult(Responder& out, uint8_t opcode, uint8_t seq, const ValidationReport& report) {
    uint8_t buf[64];
    PayloadWriter w(buf, sizeof(buf));
    w.u8(report.errorCount == 0 ? 0 : ERR_VALIDATION_FAILED);
    w.u16(report.lineCount);
    w.u16(report.errorCount);
    w.u8(report.reported);
    for (uint8_t i = 0; i < report.reported; i++) {
        w.u16(report.issues[i].line);
        w.u8(report.issues[i].code);
    }
    sendFrame(out, opcode, seq, buf, w.size());
}

void CommandProtocol::handleScriptEnd(const FrameView& f, Responder& out) {
    PayloadReader r(f.payload, f.payloadLen);
    uint16_t count = r.u16();
    if (!r.ok() || r.remaining() != 0) {
        sendError(out, f.seq, ERR_MALFORMED, f.opcode, 0);
        return;
    }
    if (!dev_.script().transferActive()) {
        sendError(out, f.seq, ERR_BAD_STATE, f.opcode, static_cast<uint16_t>(dev_.machine().state()));
        return;
    }
    ErrorCode e = dev_.script().finish(count);
    if (e == ERR_INCOMPLETE) {
        sendError(out, f.seq, e, f.opcode, dev_.script().nextExpected());
        return;
    }
    if (e != ERR_NONE) {
        dev_.script().cancel();
        dev_.machine().apply(ExecEvent::TransferFailed);
        sendError(out, f.seq, e, f.opcode, 0);
        pushPending_ = true;
        return;
    }
    ValidationReport report;
    validateScript(dev_.script().text(), dev_.script().size(), dev_.script().layout(), report);
    if (report.errorCount != 0) {
        dev_.script().clear();
        dev_.machine().apply(ExecEvent::TransferComplete);
        dev_.machine().apply(ExecEvent::Reset);
        sendValidationResult(out, OP_END_RSP, f.seq, report);
        pushPending_ = true;
        return;
    }
    dev_.machine().apply(ExecEvent::TransferComplete);
    dev_.executor().load(dev_.script().text(), dev_.script().size(), dev_.script().layout(), dev_.script().typingDelayMs());
    dev_.executor().setOptions(dev_.config().startDelayMs, dev_.config().abortOnError);
    sendValidationResult(out, OP_END_RSP, f.seq, report);
    pushPending_ = true;
}

void CommandProtocol::handleScriptCancel(const FrameView& f, Responder& out) {
    if (dev_.script().transferActive()) {
        dev_.script().cancel();
        dev_.machine().apply(ExecEvent::TransferFailed);
        pushPending_ = true;
    }
    sendAck(out, f.seq, f.opcode);
}

void CommandProtocol::handleValidate(const FrameView& f, Responder& out) {
    if (!dev_.script().loaded()) {
        sendError(out, f.seq, ERR_NO_SCRIPT, f.opcode, 0);
        return;
    }
    ValidationReport report;
    validateScript(dev_.script().text(), dev_.script().size(), dev_.script().layout(), report);
    sendValidationResult(out, OP_VALIDATE_RSP, f.seq, report);
}

void CommandProtocol::handleStart(const FrameView& f, uint32_t now, Responder& out) {
    if (!dev_.script().loaded() || !dev_.executor().hasScript()) {
        sendError(out, f.seq, ERR_NO_SCRIPT, f.opcode, 0);
        return;
    }
    dev_.executor().setOptions(dev_.config().startDelayMs, dev_.config().abortOnError);
    if (!dev_.executor().start(now)) {
        sendError(out, f.seq, ERR_BAD_STATE, f.opcode, static_cast<uint16_t>(dev_.machine().state()));
        return;
    }
    sendAck(out, f.seq, f.opcode);
    pushPending_ = true;
}

void CommandProtocol::handleGetHosts(const FrameView& f, Responder& out) {
    HostInfo hosts[kMaxHostsReported];
    size_t count = dev_.platform().listHosts(hosts, kMaxHostsReported);
    if (count > kMaxHostsReported) {
        count = kMaxHostsReported;
    }
    uint8_t buf[2 + kMaxHostsReported * (kAddressBytes + 4)];
    PayloadWriter w(buf, sizeof(buf));
    w.u8(dev_.config().outputMode);
    w.u8(static_cast<uint8_t>(count));
    for (size_t i = 0; i < count; i++) {
        w.bytes(hosts[i].address, kAddressBytes);
        w.u32(hosts[i].connectedMs / 1000);
    }
    sendFrame(out, OP_HOSTS, f.seq, buf, w.size());
}

void CommandProtocol::handleKick(const FrameView& f, Responder& out) {
    if (f.payloadLen != kAddressBytes) {
        sendError(out, f.seq, ERR_MALFORMED, f.opcode, 0);
        return;
    }
    if (!dev_.platform().kickHost(f.payload)) {
        sendError(out, f.seq, ERR_INVALID_PARAM, f.opcode, 0);
        return;
    }
    sendAck(out, f.seq, f.opcode);
}

void CommandProtocol::handleKickAll(const FrameView& f, Responder& out) {
    dev_.platform().kickAllHosts();
    sendAck(out, f.seq, f.opcode);
}

void CommandProtocol::handleSetConfig(const FrameView& f, Responder& out) {
    ExecState s = dev_.machine().state();
    if (s == ExecState::Running || s == ExecState::Paused || s == ExecState::Receiving) {
        sendError(out, f.seq, ERR_BAD_STATE, f.opcode, static_cast<uint16_t>(s));
        return;
    }
    DeviceConfig updated = dev_.config();
    PayloadReader r(f.payload, f.payloadLen);
    while (r.remaining() > 0) {
        uint8_t key = r.u8();
        uint8_t len = r.u8();
        const uint8_t* value = r.bytes(len);
        if (!r.ok()) {
            sendError(out, f.seq, ERR_MALFORMED, f.opcode, 0);
            return;
        }
        ErrorCode e = applyConfigItem(updated, key, value, len);
        if (e != ERR_NONE) {
            sendError(out, f.seq, e, f.opcode, key);
            return;
        }
    }
    dev_.config() = updated;
    if (!dev_.saveConfig()) {
        sendError(out, f.seq, ERR_INTERNAL, f.opcode, 0);
        return;
    }
    dev_.executor().setOptions(updated.startDelayMs, updated.abortOnError);
    dev_.platform().onConfigChanged(updated);
    sendInfo(out, f.seq);
}

void CommandProtocol::handleSetPin(const FrameView& f, Responder& out) {
    if (f.payloadLen != kSaltBytes + kKeyBytes) {
        sendError(out, f.seq, ERR_MALFORMED, f.opcode, 0);
        return;
    }
    Credentials updated;
    updated.valid = true;
    memcpy(updated.salt, f.payload, kSaltBytes);
    for (size_t i = 0; i < kKeyBytes; i++) {
        updated.key[i] = static_cast<uint8_t>(f.payload[kSaltBytes + i] ^ sessionPad_[i]);
    }
    dev_.credentials() = updated;
    if (!dev_.saveCredentials()) {
        sendError(out, f.seq, ERR_INTERNAL, f.opcode, 0);
        return;
    }
    secureZero(&updated, sizeof(updated));
    sendAck(out, f.seq, f.opcode);
}

void CommandProtocol::tick(uint32_t now, Responder& out) {
    dev_.tick(now);
    if (!dev_.authenticated()) {
        return;
    }
    ExecState s = dev_.machine().state();
    bool active = s == ExecState::Running || s == ExecState::Paused || s == ExecState::Receiving;
    bool changed = s != lastPushedState_;
    bool due = static_cast<int32_t>(now - lastPushMs_) >= static_cast<int32_t>(kStatusPushIntervalMs);
    if (changed || pushPending_ || (active && due)) {
        sendStatus(out, 0, now);
        lastPushedState_ = s;
        lastPushMs_ = now;
        pushPending_ = false;
    }
}

}
