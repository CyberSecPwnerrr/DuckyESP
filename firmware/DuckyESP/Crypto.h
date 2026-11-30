#pragma once

#include <stddef.h>
#include <stdint.h>

namespace duckyesp {

constexpr size_t kSha256Size = 32;

class Sha256 {
public:
    Sha256();
    void update(const uint8_t* data, size_t len);
    void finish(uint8_t out[kSha256Size]);

private:
    void block(const uint8_t* p);
    uint32_t h_[8];
    uint8_t buf_[64];
    size_t bufLen_;
    uint64_t total_;
};

void sha256(const uint8_t* data, size_t len, uint8_t out[kSha256Size]);

void hmacSha256(const uint8_t* key, size_t keyLen, const uint8_t* data, size_t dataLen, uint8_t out[kSha256Size]);

void hmacSha256Parts(const uint8_t* key, size_t keyLen, const uint8_t* const* parts, const size_t* partLens, size_t partCount, uint8_t out[kSha256Size]);

void pbkdf2HmacSha256(const uint8_t* password, size_t passwordLen, const uint8_t* salt, size_t saltLen, uint32_t iterations, uint8_t* out, size_t outLen);

bool constantTimeEqual(const uint8_t* a, const uint8_t* b, size_t len);

void secureZero(void* p, size_t len);

}
