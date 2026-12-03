#pragma once

#include <stddef.h>
#include <stdint.h>

#include "Config.h"
#include "ExecStateMachine.h"
#include "HidSink.h"
#include "KeyboardLayout.h"
#include "ScriptExpression.h"
#include "ScriptParser.h"

namespace duckyesp {

class ScriptExecutor {
public:
    ScriptExecutor(HidSink& sink, ExecStateMachine& machine);

    void load(const char* text, size_t len, Layout layout, uint16_t typingDelayMs);
    void unload();
    void setOptions(uint16_t startDelayMs, bool abortOnError);

    bool start(uint32_t now);
    bool pause(uint32_t now);
    bool resume(uint32_t now);
    void stop(uint32_t now);
    void abort(uint32_t now);
    void tick(uint32_t now);

    bool hasScript() const { return text_ != nullptr; }
    uint16_t currentLine() const { return static_cast<uint16_t>(lineNo_); }
    uint16_t totalLines() const { return static_cast<uint16_t>(totalLines_); }
    uint32_t elapsedMs(uint32_t now) const;
    uint16_t progressPermille() const;
    uint8_t lastError() const { return lastError_; }
    const char* preview() const { return preview_; }

private:
    struct Block {
        ControlKind kind;
        size_t pos;
        size_t line;
    };

    bool fetch(Command& cmd, uint32_t now);
    bool runControl(const Command& cmd, size_t lineStart, uint32_t now);
    bool enterIf(Command cond, uint32_t now);
    bool skipBlock(bool stopAtBranch, ControlKind closer, ControlKind& found, const char*& foundLine, size_t& foundLen);
    bool evaluate(const Command& cmd, int32_t& value, uint32_t now);
    bool evaluateBounded(const Command& cmd, uint32_t minValue, uint32_t maxValue, uint32_t& value, uint32_t now);
    bool pushBlock(ControlKind kind, size_t pos, size_t line, uint32_t now);
    bool failRun(uint32_t now);
    bool runCommand(const Command& cmd, uint32_t now);
    void typeNext(uint32_t now);
    bool emitKey(uint8_t modifiers, uint8_t usage, bool hasKey);
    bool applyHold(const Command& cmd);
    void clearHeld();
    bool handleSendFailure();
    void finishRun(uint32_t now, ExecEvent event, uint8_t error);
    void setPreview(const char* line, size_t len, const Command& cmd);
    static bool timeReached(uint32_t now, uint32_t target);

    HidSink& sink_;
    ExecStateMachine& machine_;
    const char* text_;
    size_t len_;
    size_t pos_;
    size_t lineNo_;
    size_t totalLines_;
    Layout layout_;
    uint16_t typingDelayMs_;
    uint16_t startDelayMs_;
    bool abortOnError_;
    uint32_t waitUntil_;
    uint32_t remainingWait_;
    uint32_t segmentStart_;
    uint32_t elapsedAccum_;
    uint8_t lastError_;
    bool typing_;
    const char* typingText_;
    size_t typingLen_;
    size_t typingPos_;
    bool typingNewline_;
    uint32_t repeatRemaining_;
    Command lastCmd_;
    bool hasLast_;
    uint8_t heldMods_;
    uint8_t heldKeys_[6];
    VariableTable vars_;
    Block blocks_[kMaxBlockDepth];
    size_t blockDepth_;
    char preview_[kCommandPreviewBytes + 1];
};

}
