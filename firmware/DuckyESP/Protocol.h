#pragma once

#include <stddef.h>
#include <stdint.h>

#include "Config.h"

namespace duckyesp {

constexpr uint8_t kFrameMagic = 0xD5;
constexpr uint8_t kFrameVersion = 0x01;
constexpr size_t kFrameHeaderSize = 6;
constexpr size_t kFrameCrcSize = 2;
constexpr size_t kMaxPayloadBytes = kMaxFrameBytes - kFrameHeaderSize - kFrameCrcSize;

enum Opcode : uint8_t {
    OP_HELLO = 0x01,
    OP_AUTH = 0x02,
    OP_GET_INFO = 0x03,
    OP_GET_STATUS = 0x04,
    OP_SCRIPT_BEGIN = 0x10,
    OP_SCRIPT_CHUNK = 0x11,
    OP_SCRIPT_END = 0x12,
    OP_SCRIPT_CANCEL = 0x13,
    OP_SCRIPT_VALIDATE = 0x14,
    OP_START = 0x20,
    OP_PAUSE = 0x21,
    OP_RESUME = 0x22,
    OP_STOP = 0x23,
    OP_ABORT = 0x24,
    OP_SET_CONFIG = 0x30,
    OP_SET_PIN = 0x31,
    OP_GET_HOSTS = 0x40,
    OP_KICK = 0x41,
    OP_KICK_ALL = 0x42,
    OP_HELLO_RSP = 0x81,
    OP_AUTH_RSP = 0x82,
    OP_INFO = 0x83,
    OP_STATUS = 0x84,
    OP_HOSTS = 0x85,
    OP_BEGIN_ACK = 0x90,
    OP_CHUNK_ACK = 0x91,
    OP_END_RSP = 0x92,
    OP_VALIDATE_RSP = 0x94,
    OP_ACK = 0xFE,
    OP_ERROR = 0xFF
};

enum ErrorCode : uint8_t {
    ERR_NONE = 0,
    ERR_MALFORMED = 1,
    ERR_BAD_CRC = 2,
    ERR_UNKNOWN_OPCODE = 3,
    ERR_NOT_AUTHENTICATED = 4,
    ERR_AUTH_FAILED = 5,
    ERR_LOCKED_OUT = 6,
    ERR_BAD_STATE = 7,
    ERR_NO_SCRIPT = 8,
    ERR_TOO_LARGE = 9,
    ERR_OUT_OF_ORDER = 10,
    ERR_INCOMPLETE = 11,
    ERR_CHECKSUM_MISMATCH = 12,
    ERR_VALIDATION_FAILED = 13,
    ERR_INVALID_PARAM = 14,
    ERR_USB_NOT_READY = 15,
    ERR_EXEC_FAILED = 16,
    ERR_ABORTED = 17,
    ERR_INTERNAL = 18,
    ERR_BUSY = 19
};

enum ScriptErrorCode : uint8_t {
    SERR_NONE = 0,
    SERR_UNKNOWN_COMMAND = 1,
    SERR_MISSING_ARGUMENT = 2,
    SERR_INVALID_ARGUMENT = 3,
    SERR_UNMAPPABLE_CHARACTER = 4,
    SERR_LINE_TOO_LONG = 5,
    SERR_REPEAT_WITHOUT_TARGET = 6,
    SERR_VALUE_OUT_OF_RANGE = 7,
    SERR_TOO_MANY_LINES = 8,
    SERR_INVALID_KEY_COMBINATION = 9,
    SERR_INVALID_ENCODING = 10,
    SERR_UNEXPECTED_ARGUMENT = 11,
    SERR_UNMATCHED_BLOCK = 12,
    SERR_BLOCK_TOO_DEEP = 13,
    SERR_TOO_MANY_VARIABLES = 14,
    SERR_UNDEFINED_VARIABLE = 15,
    SERR_INVALID_EXPRESSION = 16,
    SERR_DIVISION_BY_ZERO = 17
};

enum ConfigKey : uint8_t {
    CFG_LAYOUT = 1,
    CFG_TYPING_DELAY = 2,
    CFG_NAME = 3,
    CFG_CONNECTION_BEHAVIOR = 4,
    CFG_START_DELAY = 5,
    CFG_ABORT_ON_ERROR = 6,
    CFG_STOP_ON_DISCONNECT = 7,
    CFG_OUTPUT_MODE = 8,
    CFG_BLE_NAME = 9
};

struct FrameView {
    uint8_t opcode;
    uint8_t seq;
    const uint8_t* payload;
    uint16_t payloadLen;
};

enum class DecodeResult : uint8_t { Ok, TooShort, BadMagic, BadVersion, BadLength, BadCrc };

DecodeResult decodeFrame(const uint8_t* data, size_t len, FrameView& out);

size_t encodeFrame(uint8_t opcode, uint8_t seq, const uint8_t* payload, size_t payloadLen, uint8_t* out, size_t outCap);

class PayloadWriter {
public:
    PayloadWriter(uint8_t* buf, size_t cap) : buf_(buf), cap_(cap), len_(0), ok_(true) {}
    void u8(uint8_t v);
    void u16(uint16_t v);
    void u32(uint32_t v);
    void bytes(const uint8_t* p, size_t n);
    void str8(const char* s, size_t n);
    bool ok() const { return ok_; }
    size_t size() const { return len_; }

private:
    uint8_t* buf_;
    size_t cap_;
    size_t len_;
    bool ok_;
};

class PayloadReader {
public:
    PayloadReader(const uint8_t* buf, size_t len) : buf_(buf), len_(len), pos_(0), ok_(true) {}
    uint8_t u8();
    uint16_t u16();
    uint32_t u32();
    const uint8_t* bytes(size_t n);
    size_t remaining() const { return len_ - pos_; }
    bool ok() const { return ok_; }

private:
    const uint8_t* buf_;
    size_t len_;
    size_t pos_;
    bool ok_;
};

}
