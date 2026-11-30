#pragma once

#include <stddef.h>
#include <stdint.h>

#include "Config.h"
#include "KeyboardLayout.h"
#include "Protocol.h"

namespace duckyesp {

class ScriptStore {
public:
    ScriptStore();
    ~ScriptStore();
    ScriptStore(const ScriptStore&) = delete;
    ScriptStore& operator=(const ScriptStore&) = delete;

    ErrorCode begin(uint32_t totalLen, uint32_t crc32, uint8_t layoutId, uint16_t typingDelayMs);
    ErrorCode chunk(uint16_t index, const uint8_t* data, size_t len, uint16_t& nextExpected);
    ErrorCode finish(uint16_t chunkCount);
    void cancel();
    void clear();

    bool transferActive() const { return receiving_; }
    bool loaded() const { return loaded_; }
    const char* text() const { return reinterpret_cast<const char*>(buffer_); }
    size_t size() const { return loaded_ ? total_ : received_; }
    Layout layout() const { return layout_; }
    uint16_t typingDelayMs() const { return typingDelayMs_; }
    uint16_t nextExpected() const { return nextExpected_; }
    void setLayout(Layout layout) { layout_ = layout; }

private:
    uint8_t* buffer_;
    size_t capacity_;
    size_t total_;
    size_t received_;
    uint32_t crc_;
    uint16_t nextExpected_;
    Layout layout_;
    uint16_t typingDelayMs_;
    bool receiving_;
    bool loaded_;
};

}
