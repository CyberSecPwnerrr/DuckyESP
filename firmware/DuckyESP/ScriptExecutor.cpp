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
      hasLast_(false) {
    memset(&lastCmd_, 0, sizeof(lastCmd_));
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
    machine_.apply(ExecEvent::Start);
    pos_ = 0;
    lineNo_ = 0;
    typing_ = false;
    repeatRemaining_ = 0;
    hasLast_ = false;
    lastError_ = 0;
    elapsedAccum_ = 0;
    segmentStart_ = now;
    waitUntil_ = now + startDelayMs_;
    remainingWait_ = 0;
    preview_[0] = 0;
    return true;
}

void ScriptExecutor::finishRun(uint32_t now, ExecEvent event, uint8_t error) {
    sink_.releaseAll();
    if (machine_.state() == ExecState::Running) {
        elapsedAccum_ += now - segmentStart_;
    }
    machine_.apply(event);
    if (error != 0) {
        lastError_ = error;
    }
    typing_ = false;
    repeatRemaining_ = 0;
}

bool ScriptExecutor::pause(uint32_t now) {
    if (!machine_.canApply(ExecEvent::Pause) || machine_.state() != ExecState::Running) {
        return false;
    }
    sink_.releaseAll();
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
    ExecState s = machine_.state();
    if (s == ExecState::Running || s == ExecState::Paused) {
        finishRun(now, ExecEvent::Stop, 0);
    }
}

void ScriptExecutor::abort(uint32_t now) {
    sink_.block();
    sink_.releaseAll();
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

bool ScriptExecutor::fetch(Command& cmd, uint32_t now) {
    if (repeatRemaining_ > 0 && hasLast_) {
        repeatRemaining_--;
        cmd = lastCmd_;
        return true;
    }
    repeatRemaining_ = 0;
    for (;;) {
        const char* line = nullptr;
        size_t lineLen = 0;
        if (!nextScriptLine(text_, len_, pos_, line, lineLen)) {
            return false;
        }
        lineNo_++;
        Command parsed;
        ParseError err;
        if (!parseLine(line, lineLen, layout_, hasLast_, parsed, err)) {
            finishRun(now, ExecEvent::Fail, ERR_EXEC_FAILED);
            return false;
        }
        if (parsed.type == CommandType::Nop) {
            continue;
        }
        setPreview(line, lineLen, parsed);
        if (parsed.type == CommandType::Repeat) {
            repeatRemaining_ = parsed.value;
            if (repeatRemaining_ > 0 && hasLast_) {
                repeatRemaining_--;
                cmd = lastCmd_;
                return true;
            }
            continue;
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
    bool pressed = sink_.sendReport(modifiers, keys);
    sink_.releaseAll();
    return pressed;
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
