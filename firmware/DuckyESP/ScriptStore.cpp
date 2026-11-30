#include "ScriptStore.h"

#include <stdlib.h>
#include <string.h>

#include "Crc.h"

namespace duckyesp {

ScriptStore::ScriptStore()
    : buffer_(nullptr),
      capacity_(0),
      total_(0),
      received_(0),
      crc_(0),
      nextExpected_(0),
      layout_(Layout::EN),
      typingDelayMs_(kDefaultTypingDelayMs),
      receiving_(false),
      loaded_(false) {}

ScriptStore::~ScriptStore() {
    free(buffer_);
}

void ScriptStore::clear() {
    free(buffer_);
    buffer_ = nullptr;
    capacity_ = 0;
    total_ = 0;
    received_ = 0;
    crc_ = 0;
    nextExpected_ = 0;
    receiving_ = false;
    loaded_ = false;
}

void ScriptStore::cancel() {
    clear();
}

ErrorCode ScriptStore::begin(uint32_t totalLen, uint32_t crc32, uint8_t layoutId, uint16_t typingDelayMs) {
    clear();
    if (totalLen == 0 || totalLen > kMaxScriptBytes) {
        return ERR_TOO_LARGE;
    }
    Layout layout;
    if (!layoutFromId(layoutId, layout) || typingDelayMs > kMaxTypingDelayMs) {
        return ERR_INVALID_PARAM;
    }
    buffer_ = static_cast<uint8_t*>(malloc(static_cast<size_t>(totalLen) + 1));
    if (buffer_ == nullptr) {
        return ERR_INTERNAL;
    }
    capacity_ = totalLen;
    total_ = totalLen;
    received_ = 0;
    crc_ = crc32;
    nextExpected_ = 0;
    layout_ = layout;
    typingDelayMs_ = typingDelayMs;
    receiving_ = true;
    loaded_ = false;
    buffer_[0] = 0;
    return ERR_NONE;
}

ErrorCode ScriptStore::chunk(uint16_t index, const uint8_t* data, size_t len, uint16_t& nextExpected) {
    if (!receiving_) {
        return ERR_BAD_STATE;
    }
    nextExpected = nextExpected_;
    if (len == 0 || len > kMaxChunkBytes) {
        return ERR_MALFORMED;
    }
    if (index < nextExpected_) {
        return ERR_NONE;
    }
    if (index > nextExpected_) {
        return ERR_OUT_OF_ORDER;
    }
    if (received_ + len > capacity_) {
        return ERR_TOO_LARGE;
    }
    memcpy(buffer_ + received_, data, len);
    received_ += len;
    buffer_[received_] = 0;
    nextExpected_ = static_cast<uint16_t>(nextExpected_ + 1);
    nextExpected = nextExpected_;
    return ERR_NONE;
}

ErrorCode ScriptStore::finish(uint16_t chunkCount) {
    if (!receiving_) {
        return ERR_BAD_STATE;
    }
    if (chunkCount != nextExpected_ || received_ != total_) {
        return ERR_INCOMPLETE;
    }
    if (crc32Ieee(buffer_, received_) != crc_) {
        return ERR_CHECKSUM_MISMATCH;
    }
    receiving_ = false;
    loaded_ = true;
    return ERR_NONE;
}

}
