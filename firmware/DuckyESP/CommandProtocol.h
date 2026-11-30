#pragma once

#include <stddef.h>
#include <stdint.h>

#include "DeviceStateManager.h"
#include "Platform.h"
#include "Protocol.h"

namespace duckyesp {

class CommandProtocol {
public:
    explicit CommandProtocol(DeviceStateManager& device);

    void onFrame(const uint8_t* data, size_t len, uint32_t now, Responder& out);
    void onConnected();
    void onDisconnected(uint32_t now);
    void tick(uint32_t now, Responder& out);

    static const char* errorMessage(uint8_t code);

private:
    void handleHello(const FrameView& f, uint32_t now, Responder& out);
    void handleAuth(const FrameView& f, uint32_t now, Responder& out);
    void handleScriptBegin(const FrameView& f, Responder& out);
    void handleScriptChunk(const FrameView& f, Responder& out);
    void handleScriptEnd(const FrameView& f, Responder& out);
    void handleScriptCancel(const FrameView& f, Responder& out);
    void handleValidate(const FrameView& f, Responder& out);
    void handleStart(const FrameView& f, uint32_t now, Responder& out);
    void handleSetConfig(const FrameView& f, Responder& out);
    void handleSetPin(const FrameView& f, Responder& out);
    void handleGetHosts(const FrameView& f, Responder& out);
    void handleKick(const FrameView& f, Responder& out);
    void handleKickAll(const FrameView& f, Responder& out);

    void sendFrame(Responder& out, uint8_t opcode, uint8_t seq, const uint8_t* payload, size_t len);
    void sendAck(Responder& out, uint8_t seq, uint8_t opcode);
    void sendError(Responder& out, uint8_t seq, uint8_t code, uint8_t opcode, uint16_t detail);
    void sendInfo(Responder& out, uint8_t seq);
    void sendStatus(Responder& out, uint8_t seq, uint32_t now);
    void sendValidationResult(Responder& out, uint8_t opcode, uint8_t seq, const ValidationReport& report);
    bool lockedOut(uint32_t now, uint16_t& remainingSeconds) const;

    DeviceStateManager& dev_;
    uint8_t serverNonce_[kNonceBytes];
    bool nonceValid_;
    uint8_t sessionPad_[kKeyBytes];
    uint8_t authFailures_;
    bool lockoutActive_;
    uint32_t lockoutUntil_;
    ExecState lastPushedState_;
    uint32_t lastPushMs_;
    bool pushPending_;
};

}
