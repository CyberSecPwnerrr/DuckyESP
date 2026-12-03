#include "ScriptExecutor.h"

#include <stdio.h>
#include <string.h>

#include "Utf8.h"

namespace duckyesp {

namespace {

constexpr uint8_t kUsageEnter = 0x28;
constexpr uint8_t kUsageSpace = 0x2C;

}

ScriptExecutor::ScriptExecutor(HidSink& sink, ExecStateMachine& machine)
    : sink_(sink),
      machine_(machine),
      text_(nullptr),
      len_(0),
      pos_(0),
      lineNo_(0),
      totalLines_(0),
      layout_(Layout::EN),
      typingDelayMs_(kDefaultTypingDelayMs),
      startDelayMs_(0),
      abortOnError_(true),
      waitUntil_(0),
      remainingWait_(0),
      segmentStart_(0),
      elapsedAccum_(0),
      lastError_(0),
      typing_(false),
      typingText_(nullptr),
      typingLen_(0),
      typingPos_(0),
      typingNewline_(false),
      repeatRemaining_(0),
      hasLast_(false),
      heldMods_(0),
      blockDepth_(0) {
    memset(heldKeys_, 0, sizeof(heldKeys_));
    memset(&lastCmd_, 0, sizeof(lastCmd_));
    memset(blocks_, 0, sizeof(blocks_));
    preview_[0] = 0;
}

void ScriptExecutor::load(const char* text, size_t len, Layout layout, uint16_t typingDelayMs) {
    text_ = text;
    len_ = len;
    layout_ = layout;
    typingDelayMs_ = typingDelayMs;
    totalLines_ = countScriptLines(text, len);
    pos_ = 0;
    lineNo_ = 0;
    lastError_ = 0;
    elapsedAccum_ = 0;
    preview_[0] = 0;
    blockDepth_ = 0;
    vars_.clear();
    collectVariables(text, len, vars_);
}

void ScriptExecutor::unload() {
    text_ = nullptr;
    len_ = 0;
    totalLines_ = 0;
    pos_ = 0;
    lineNo_ = 0;
    typing_ = false;
    repeatRemaining_ = 0;
    hasLast_ = false;
    preview_[0] = 0;
    blockDepth_ = 0;
    vars_.clear();
}

void ScriptExecutor::setOptions(uint16_t startDelayMs, bool abortOnError) {
    startDelayMs_ = startDelayMs;
    abortOnError_ = abortOnError;
}

bool ScriptExecutor::timeReached(uint32_t now, uint32_t target) {
    return static_cast<int32_t>(now - target) >= 0;
}

uint32_t ScriptExecutor::elapsedMs(uint32_t now) const {
    if (machine_.state() == ExecState::Running) {
        return elapsedAccum_ + (now - segmentStart_);
    }
    return elapsedAccum_;
}

uint16_t ScriptExecutor::progressPermille() const {
    ExecState s = machine_.state();
    if (s == ExecState::Completed) {
        return 1000;
    }
    if (totalLines_ == 0 || lineNo_ == 0) {
        return 0;
    }
    size_t done = lineNo_ - 1;
    size_t value = done * 1000 / totalLines_;
    return static_cast<uint16_t>(value > 1000 ? 1000 : value);
}

bool ScriptExecutor::start(uint32_t now) {
    if (text_ == nullptr || !machine_.canApply(ExecEvent::Start)) {
        return false;
    }
    sink_.unblock();
    sink_.releaseAll();
    clearHeld();
    machine_.apply(ExecEvent::Start);
    pos_ = 0;
    lineNo_ = 0;
    typing_ = false;
    repeatRemaining_ = 0;
    hasLast_ = false;
    blockDepth_ = 0;
    vars_.resetValues();
    lastError_ = 0;
    elapsedAccum_ = 0;
    segmentStart_ = now;
    waitUntil_ = now + startDelayMs_;
    remainingWait_ = 0;
    preview_[0] = 0;
    return true;
}

void ScriptExecutor::clearHeld() {
    heldMods_ = 0;
    memset(heldKeys_, 0, sizeof(heldKeys_));
}

void ScriptExecutor::finishRun(uint32_t now, ExecEvent event, uint8_t error) {
    sink_.releaseAll();
    clearHeld();
    if (machine_.state() == ExecState::Running) {
        elapsedAccum_ += now - segmentStart_;
    }
    machine_.apply(event);
    if (error != 0) {
        lastError_ = error;
    }
    typing_ = false;
    repeatRemaining_ = 0;
    blockDepth_ = 0;
}

bool ScriptExecutor::pause(uint32_t now) {
    if (!machine_.canApply(ExecEvent::Pause) || machine_.state() != ExecState::Running) {
        return false;
    }
    sink_.releaseAll();
    clearHeld();
    elapsedAccum_ += now - segmentStart_;
    remainingWait_ = timeReached(now, waitUntil_) ? 0 : waitUntil_ - now;
    machine_.apply(ExecEvent::Pause);
    return true;
}

bool ScriptExecutor::resume(uint32_t now) {
    if (machine_.state() != ExecState::Paused) {
        return false;
    }
    if (sink_.blocked()) {
        return false;
    }
    machine_.apply(ExecEvent::Resume);
    segmentStart_ = now;
    waitUntil_ = now + remainingWait_;
    return true;
}

void ScriptExecutor::stop(uint32_t now) {
    sink_.releaseAll();
    clearHeld();
    ExecState s = machine_.state();
    if (s == ExecState::Running || s == ExecState::Paused) {
        finishRun(now, ExecEvent::Stop, 0);
    }
}

void ScriptExecutor::abort(uint32_t now) {
    sink_.block();
    sink_.releaseAll();
    clearHeld();
    ExecState s = machine_.state();
    if (s == ExecState::Running || s == ExecState::Paused) {
        finishRun(now, ExecEvent::Abort, ERR_ABORTED);
    }
}

void ScriptExecutor::setPreview(const char* line, size_t len, const Command& cmd) {
    if (cmd.type == CommandType::Text || cmd.type == CommandType::TextLine) {
        snprintf(preview_, sizeof(preview_), "%s [%u chars]", cmd.type == CommandType::Text ? "STRING" : "STRINGLN",
                 static_cast<unsigned>(cmd.textLen > 9999 ? 9999 : cmd.textLen));
        return;
    }
    size_t n = len;
    if (n > kCommandPreviewBytes) {
        n = kCommandPreviewBytes;
        while (n > 0 && (static_cast<uint8_t>(line[n]) & 0xC0) == 0x80) {
            n--;
        }
    }
    memcpy(preview_, line, n);
    preview_[n] = 0;
}

bool ScriptExecutor::failRun(uint32_t now) {
    finishRun(now, ExecEvent::Fail, ERR_EXEC_FAILED);
    return false;
}

bool ScriptExecutor::evaluate(const Command& cmd, int32_t& value, uint32_t now) {
    ExprError error;
    if (!evaluateExpression(cmd.expr, cmd.exprLen, &vars_, true, value, error)) {
        return failRun(now);
    }
    return true;
}

bool ScriptExecutor::evaluateBounded(const Command& cmd, uint32_t minValue, uint32_t maxValue, uint32_t& value, uint32_t now) {
    int32_t raw = 0;
    if (!evaluate(cmd, raw, now)) {
        return false;
    }
    if (raw < 0 || static_cast<uint32_t>(raw) < minValue || static_cast<uint32_t>(raw) > maxValue) {
        return failRun(now);
    }
    value = static_cast<uint32_t>(raw);
    return true;
}

bool ScriptExecutor::pushBlock(ControlKind kind, size_t pos, size_t line, uint32_t now) {
    if (blockDepth_ >= kMaxBlockDepth) {
        return failRun(now);
    }
    blocks_[blockDepth_].kind = kind;
    blocks_[blockDepth_].pos = pos;
    blocks_[blockDepth_].line = line;
    blockDepth_++;
    return true;
}

bool ScriptExecutor::skipBlock(bool stopAtBranch, ControlKind closer, ControlKind& found, const char*& foundLine, size_t& foundLen) {
    size_t depth = 0;
    bool inBlock = false;
    for (;;) {
        const char* line = nullptr;
        size_t lineLen = 0;
        if (!nextScriptLine(text_, len_, pos_, line, lineLen)) {
            return false;
        }
        lineNo_++;
        if (inBlock) {
            inBlock = !isBlockCommentEnd(line, lineLen);
            continue;
        }
        if (isBlockCommentStart(line, lineLen)) {
            inBlock = true;
            continue;
        }
        ControlKind kind = classifyControl(line, lineLen);
        switch (kind) {
            case ControlKind::If:
            case ControlKind::While:
                depth++;
                break;
            case ControlKind::EndIf:
            case ControlKind::EndWhile:
                if (depth == 0) {
                    if (kind != closer) {
                        return false;
                    }
                    found = kind;
                    foundLine = line;
                    foundLen = lineLen;
                    return true;
                }
                depth--;
                break;
            case ControlKind::ElseIf:
            case ControlKind::Else:
                if (depth == 0 && stopAtBranch) {
                    found = kind;
                    foundLine = line;
                    foundLen = lineLen;
                    return true;
                }
                break;
            default:
                break;
        }
    }
}

bool ScriptExecutor::enterIf(Command cond, uint32_t now) {
    for (;;) {
        int32_t value = 0;
        if (!evaluate(cond, value, now)) {
            return false;
        }
        if (value != 0) {
            return pushBlock(ControlKind::If, 0, 0, now);
        }
        ControlKind found = ControlKind::None;
        const char* foundLine = nullptr;
        size_t foundLen = 0;
        if (!skipBlock(true, ControlKind::EndIf, found, foundLine, foundLen)) {
            return failRun(now);
        }
        if (found == ControlKind::EndIf) {
            return true;
        }
        if (found == ControlKind::Else) {
            return pushBlock(ControlKind::If, 0, 0, now);
        }
        ParseError err;
        if (!parseLine(foundLine, foundLen, layout_, false, cond, err) || cond.type != CommandType::ElseIf) {
            return failRun(now);
        }
    }
}

bool ScriptExecutor::runControl(const Command& cmd, size_t lineStart, uint32_t now) {
    switch (cmd.type) {
        case CommandType::Var:
        case CommandType::Assign: {
            int32_t value = 0;
            if (!evaluate(cmd, value, now)) {
                return false;
            }
            int index = cmd.type == CommandType::Var ? vars_.declare(cmd.name, cmd.nameLen) : vars_.find(cmd.name, cmd.nameLen);
            if (index < 0) {
                return failRun(now);
            }
            vars_.set(index, value);
            return true;
        }
        case CommandType::If:
            return enterIf(cmd, now);
        case CommandType::ElseIf:
        case CommandType::Else: {
            if (blockDepth_ == 0 || blocks_[blockDepth_ - 1].kind != ControlKind::If) {
                return failRun(now);
            }
            ControlKind found = ControlKind::None;
            const char* foundLine = nullptr;
            size_t foundLen = 0;
            if (!skipBlock(false, ControlKind::EndIf, found, foundLine, foundLen)) {
                return failRun(now);
            }
            blockDepth_--;
            return true;
        }
        case CommandType::EndIf:
            if (blockDepth_ == 0 || blocks_[blockDepth_ - 1].kind != ControlKind::If) {
                return failRun(now);
            }
            blockDepth_--;
            return true;
        case CommandType::While: {
            int32_t value = 0;
            if (!evaluate(cmd, value, now)) {
                return false;
            }
            if (value != 0) {
                return pushBlock(ControlKind::While, lineStart, lineNo_ - 1, now);
            }
            ControlKind found = ControlKind::None;
            const char* foundLine = nullptr;
            size_t foundLen = 0;
            if (!skipBlock(false, ControlKind::EndWhile, found, foundLine, foundLen)) {
                return failRun(now);
            }
            return true;
        }
        case CommandType::EndWhile: {
            if (blockDepth_ == 0 || blocks_[blockDepth_ - 1].kind != ControlKind::While) {
                return failRun(now);
            }
            blockDepth_--;
            pos_ = blocks_[blockDepth_].pos;
            lineNo_ = blocks_[blockDepth_].line;
            return true;
        }
        default:
            return failRun(now);
    }
}

bool ScriptExecutor::fetch(Command& cmd, uint32_t now) {
    if (repeatRemaining_ > 0 && hasLast_) {
        repeatRemaining_--;
        cmd = lastCmd_;
        return true;
    }
    repeatRemaining_ = 0;
    bool inBlock = false;
    size_t controlSteps = 0;
    for (;;) {
        const char* line = nullptr;
        size_t lineLen = 0;
        size_t lineStart = pos_;
        if (!nextScriptLine(text_, len_, pos_, line, lineLen)) {
            return false;
        }
        lineNo_++;
        if (inBlock) {
            inBlock = !isBlockCommentEnd(line, lineLen);
            continue;
        }
        if (isBlockCommentStart(line, lineLen)) {
            inBlock = true;
            continue;
        }
        Command parsed;
        ParseError err;
        if (!parseLine(line, lineLen, layout_, hasLast_, parsed, err)) {
            return failRun(now);
        }
        if (parsed.type == CommandType::Nop) {
            continue;
        }
        setPreview(line, lineLen, parsed);
        if (isControlCommand(parsed.type)) {
            hasLast_ = false;
            if (!runControl(parsed, lineStart, now)) {
                return false;
            }
            if (++controlSteps >= kMaxControlStepsPerTick) {
                memset(&cmd, 0, sizeof(cmd));
                cmd.type = CommandType::Nop;
                return true;
            }
            continue;
        }
        if (parsed.type == CommandType::Repeat) {
            uint32_t count = parsed.value;
            if (parsed.expr != nullptr && !evaluateBounded(parsed, 1, kMaxRepeat, count, now)) {
                return false;
            }
            repeatRemaining_ = count;
            if (repeatRemaining_ > 0 && hasLast_) {
                repeatRemaining_--;
                cmd = lastCmd_;
                return true;
            }
            continue;
        }
        if (parsed.type == CommandType::Delay && parsed.expr != nullptr) {
            uint32_t millis = 0;
            if (!evaluateBounded(parsed, kMinDelayMs, kMaxDelayMs, millis, now)) {
                return false;
            }
            parsed.value = millis;
            parsed.expr = nullptr;
            parsed.exprLen = 0;
        }
        lastCmd_ = parsed;
        hasLast_ = true;
        cmd = parsed;
        return true;
    }
}

bool ScriptExecutor::handleSendFailure() {
    return !sink_.blocked() && !abortOnError_;
}

bool ScriptExecutor::emitKey(uint8_t modifiers, uint8_t usage, bool hasKey) {
    uint8_t keys[6] = {hasKey ? usage : static_cast<uint8_t>(0), 0, 0, 0, 0, 0};
    if (sink_.blocked()) {
        return false;
    }
    bool anyHeld = heldMods_ != 0;
    size_t slot = hasKey ? 1 : 0;
    for (size_t i = 0; i < 6; i++) {
        if (heldKeys_[i] == 0) {
            continue;
        }
        anyHeld = true;
        if (hasKey && heldKeys_[i] == usage) {
            continue;
        }
        if (slot < 6) {
            keys[slot++] = heldKeys_[i];
        }
    }
    bool pressed = sink_.sendReport(static_cast<uint8_t>(modifiers | heldMods_), keys);
    if (anyHeld) {
        pressed = sink_.sendReport(heldMods_, heldKeys_) && pressed;
    } else {
        sink_.releaseAll();
    }
    return pressed;
}

bool ScriptExecutor::applyHold(const Command& cmd) {
    if (sink_.blocked()) {
        return false;
    }
    if (cmd.type == CommandType::ReleaseAll) {
        clearHeld();
        sink_.releaseAll();
        return true;
    }
    if (cmd.type == CommandType::Hold) {
        heldMods_ = static_cast<uint8_t>(heldMods_ | cmd.modifiers);
        if (cmd.hasKey) {
            bool present = false;
            for (size_t i = 0; i < 6; i++) {
                present = present || heldKeys_[i] == cmd.usage;
            }
            if (!present) {
                size_t i = 0;
                while (i < 6 && heldKeys_[i] != 0) {
                    i++;
                }
                if (i == 6) {
                    return false;
                }
                heldKeys_[i] = cmd.usage;
            }
        }
    } else {
        heldMods_ = static_cast<uint8_t>(heldMods_ & ~cmd.modifiers);
        if (cmd.hasKey) {
            for (size_t i = 0; i < 6; i++) {
                if (heldKeys_[i] == cmd.usage) {
                    heldKeys_[i] = 0;
                }
            }
        }
    }
    bool any = heldMods_ != 0;
    for (size_t i = 0; i < 6; i++) {
        any = any || heldKeys_[i] != 0;
    }
    if (!any) {
        sink_.releaseAll();
        return true;
    }
    return sink_.sendReport(heldMods_, heldKeys_);
}

void ScriptExecutor::typeNext(uint32_t now) {
    bool ok = true;
    if (typingPos_ < typingLen_) {
        uint32_t cp = 0;
        size_t used = decodeUtf8(typingText_ + typingPos_, typingLen_ - typingPos_, cp);
        KeyStroke ks;
        if (used == 0 || !lookupKey(layout_, cp, ks)) {
            finishRun(now, ExecEvent::Fail, ERR_EXEC_FAILED);
            return;
        }
        ok = emitKey(ks.modifiers, ks.usage, true);
        if (ok && ks.dead) {
            ok = emitKey(0, kUsageSpace, true);
        }
        typingPos_ += used;
    } else {
        ok = emitKey(0, kUsageEnter, true);
        typingNewline_ = false;
    }
    if (!ok) {
        if (sink_.blocked()) {
            abort(now);
            return;
        }
        if (!handleSendFailure()) {
            finishRun(now, ExecEvent::Fail, ERR_EXEC_FAILED);
            return;
        }
    }
    if (typingPos_ >= typingLen_ && !typingNewline_) {
        typing_ = false;
    }
    waitUntil_ = now + typingDelayMs_;
}

bool ScriptExecutor::runCommand(const Command& cmd, uint32_t now) {
    switch (cmd.type) {
        case CommandType::Delay:
            waitUntil_ = now + cmd.value;
            return true;
        case CommandType::Hold:
        case CommandType::Release:
        case CommandType::ReleaseAll: {
            bool ok = applyHold(cmd);
            if (!ok) {
                if (sink_.blocked()) {
                    abort(now);
                    return true;
                }
                if (!handleSendFailure()) {
                    finishRun(now, ExecEvent::Fail, ERR_EXEC_FAILED);
                    return true;
                }
            }
            waitUntil_ = now + typingDelayMs_;
            return true;
        }
        case CommandType::DefaultDelay:
            typingDelayMs_ = static_cast<uint16_t>(cmd.value);
            return true;
        case CommandType::Key: {
            bool ok = emitKey(cmd.modifiers, cmd.usage, cmd.hasKey);
            if (!ok) {
                if (sink_.blocked()) {
                    abort(now);
                    return true;
                }
                if (!handleSendFailure()) {
                    finishRun(now, ExecEvent::Fail, ERR_EXEC_FAILED);
                    return true;
                }
            }
            waitUntil_ = now + typingDelayMs_;
            return true;
        }
        case CommandType::Text:
        case CommandType::TextLine:
            typing_ = true;
            typingText_ = cmd.text;
            typingLen_ = cmd.textLen;
            typingPos_ = 0;
            typingNewline_ = cmd.type == CommandType::TextLine;
            typeNext(now);
            return true;
        default:
            return false;
    }
}

void ScriptExecutor::tick(uint32_t now) {
    if (machine_.state() != ExecState::Running) {
        return;
    }
    if (sink_.blocked()) {
        abort(now);
        return;
    }
    if (!timeReached(now, waitUntil_)) {
        return;
    }
    if (typing_) {
        typeNext(now);
        return;
    }
    Command cmd;
    if (!fetch(cmd, now)) {
        if (machine_.state() == ExecState::Running) {
            finishRun(now, ExecEvent::Finished, 0);
        }
        return;
    }
    runCommand(cmd, now);
}

}
