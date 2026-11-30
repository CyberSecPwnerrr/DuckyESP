#include "Protocol.h"

#include <string.h>

#include "Crc.h"

namespace duckyesp {

DecodeResult decodeFrame(const uint8_t* data, size_t len, FrameView& out) {
    if (data == nullptr || len < kFrameHeaderSize + kFrameCrcSize) {
        return DecodeResult::TooShort;
    }
    if (data[0] != kFrameMagic) {
        return DecodeResult::BadMagic;
    }
    if (data[1] != kFrameVersion) {
        return DecodeResult::BadVersion;
    }
    uint16_t payloadLen = static_cast<uint16_t>(data[4] | (data[5] << 8));
    if (payloadLen > kMaxPayloadBytes || len != kFrameHeaderSize + payloadLen + kFrameCrcSize) {
        return DecodeResult::BadLength;
    }
    size_t crcPos = kFrameHeaderSize + payloadLen;
    uint16_t expected = static_cast<uint16_t>(data[crcPos] | (data[crcPos + 1] << 8));
    if (crc16Ccitt(data, crcPos) != expected) {
        return DecodeResult::BadCrc;
    }
    out.opcode = data[2];
    out.seq = data[3];
    out.payload = data + kFrameHeaderSize;
    out.payloadLen = payloadLen;
    return DecodeResult::Ok;
}

size_t encodeFrame(uint8_t opcode, uint8_t seq, const uint8_t* payload, size_t payloadLen, uint8_t* out, size_t outCap) {
    if (payloadLen > kMaxPayloadBytes) {
        return 0;
    }
    size_t total = kFrameHeaderSize + payloadLen + kFrameCrcSize;
    if (out == nullptr || outCap < total || (payloadLen > 0 && payload == nullptr)) {
        return 0;
    }
    out[0] = kFrameMagic;
    out[1] = kFrameVersion;
    out[2] = opcode;
    out[3] = seq;
    out[4] = static_cast<uint8_t>(payloadLen & 0xFF);
    out[5] = static_cast<uint8_t>(payloadLen >> 8);
    if (payloadLen > 0) {
        memcpy(out + kFrameHeaderSize, payload, payloadLen);
    }
    uint16_t crc = crc16Ccitt(out, kFrameHeaderSize + payloadLen);
    out[kFrameHeaderSize + payloadLen] = static_cast<uint8_t>(crc & 0xFF);
    out[kFrameHeaderSize + payloadLen + 1] = static_cast<uint8_t>(crc >> 8);
    return total;
}

void PayloadWriter::u8(uint8_t v) {
    if (len_ + 1 > cap_) {
        ok_ = false;
        return;
    }
    buf_[len_++] = v;
}

void PayloadWriter::u16(uint16_t v) {
    u8(static_cast<uint8_t>(v & 0xFF));
    u8(static_cast<uint8_t>(v >> 8));
}

void PayloadWriter::u32(uint32_t v) {
    u16(static_cast<uint16_t>(v & 0xFFFF));
    u16(static_cast<uint16_t>(v >> 16));
}

void PayloadWriter::bytes(const uint8_t* p, size_t n) {
    if (len_ + n > cap_) {
        ok_ = false;
        return;
    }
    if (n > 0) {
        memcpy(buf_ + len_, p, n);
    }
    len_ += n;
}

void PayloadWriter::str8(const char* s, size_t n) {
    if (n > 255) {
        ok_ = false;
        return;
    }
    u8(static_cast<uint8_t>(n));
    bytes(reinterpret_cast<const uint8_t*>(s), n);
}

uint8_t PayloadReader::u8() {
    if (pos_ + 1 > len_) {
        ok_ = false;
        return 0;
    }
    return buf_[pos_++];
}

uint16_t PayloadReader::u16() {
    uint16_t lo = u8();
    uint16_t hi = u8();
    return static_cast<uint16_t>(lo | (hi << 8));
}

uint32_t PayloadReader::u32() {
    uint32_t lo = u16();
    uint32_t hi = u16();
    return lo | (hi << 16);
}

const uint8_t* PayloadReader::bytes(size_t n) {
    if (pos_ + n > len_) {
        ok_ = false;
        return nullptr;
    }
    const uint8_t* p = buf_ + pos_;
    pos_ += n;
    return p;
}

}
