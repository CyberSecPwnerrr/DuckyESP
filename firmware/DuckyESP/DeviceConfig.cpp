#include "DeviceConfig.h"

#include <string.h>

#include "Crypto.h"
#include "KeyboardLayout.h"

namespace duckyesp {

void setDefaultConfig(DeviceConfig& config) {
    config.layout = static_cast<uint8_t>(Layout::EN);
    config.typingDelayMs = kDefaultTypingDelayMs;
    config.startDelayMs = kDefaultStartDelayMs;
    config.connectionBehavior = 0;
    config.abortOnError = true;
    config.stopOnDisconnect = true;
    memset(config.name, 0, sizeof(config.name));
    strncpy(config.name, kDefaultDeviceName, kMaxNameLength);
    config.outputMode = kOutputModeUsb;
    memset(config.bleName, 0, sizeof(config.bleName));
    strncpy(config.bleName, kDefaultBleName, kMaxNameLength);
}

bool isValidDeviceName(const char* name, size_t len) {
    if (len == 0 || len > kMaxNameLength) {
        return false;
    }
    if (name[0] == ' ' || name[len - 1] == ' ') {
        return false;
    }
    for (size_t i = 0; i < len; i++) {
        char c = name[i];
        bool ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == ' ' || c == '_' || c == '-';
        if (!ok) {
            return false;
        }
    }
    return true;
}

ErrorCode applyConfigItem(DeviceConfig& config, uint8_t key, const uint8_t* value, size_t len) {
    switch (key) {
        case CFG_LAYOUT: {
            Layout l;
            if (len != 1 || !layoutFromId(value[0], l)) {
                return ERR_INVALID_PARAM;
            }
            config.layout = value[0];
            return ERR_NONE;
        }
        case CFG_TYPING_DELAY: {
            if (len != 2) {
                return ERR_INVALID_PARAM;
            }
            uint16_t v = static_cast<uint16_t>(value[0] | (value[1] << 8));
            if (v > kMaxTypingDelayMs) {
                return ERR_INVALID_PARAM;
            }
            config.typingDelayMs = v;
            return ERR_NONE;
        }
        case CFG_NAME: {
            if (!isValidDeviceName(reinterpret_cast<const char*>(value), len)) {
                return ERR_INVALID_PARAM;
            }
            memset(config.name, 0, sizeof(config.name));
            memcpy(config.name, value, len);
            return ERR_NONE;
        }
        case CFG_CONNECTION_BEHAVIOR: {
            if (len != 1 || value[0] > 1) {
                return ERR_INVALID_PARAM;
            }
            config.connectionBehavior = value[0];
            return ERR_NONE;
        }
        case CFG_START_DELAY: {
            if (len != 2) {
                return ERR_INVALID_PARAM;
            }
            uint16_t v = static_cast<uint16_t>(value[0] | (value[1] << 8));
            if (v > kMaxStartDelayMs) {
                return ERR_INVALID_PARAM;
            }
            config.startDelayMs = v;
            return ERR_NONE;
        }
        case CFG_ABORT_ON_ERROR: {
            if (len != 1 || value[0] > 1) {
                return ERR_INVALID_PARAM;
            }
            config.abortOnError = value[0] == 1;
            return ERR_NONE;
        }
        case CFG_STOP_ON_DISCONNECT: {
            if (len != 1 || value[0] > 1) {
                return ERR_INVALID_PARAM;
            }
            config.stopOnDisconnect = value[0] == 1;
            return ERR_NONE;
        }
        case CFG_OUTPUT_MODE: {
            if (len != 1 || value[0] > kOutputModeBle) {
                return ERR_INVALID_PARAM;
            }
            config.outputMode = value[0];
            return ERR_NONE;
        }
        case CFG_BLE_NAME: {
            if (!isValidDeviceName(reinterpret_cast<const char*>(value), len)) {
                return ERR_INVALID_PARAM;
            }
            memset(config.bleName, 0, sizeof(config.bleName));
            memcpy(config.bleName, value, len);
            return ERR_NONE;
        }
        default:
            return ERR_INVALID_PARAM;
    }
}

void deriveKeyFromPin(const char* pin, size_t pinLen, const uint8_t* salt, uint8_t* keyOut) {
    pbkdf2HmacSha256(reinterpret_cast<const uint8_t*>(pin), pinLen, salt, kSaltBytes, kPinIterations, keyOut, kKeyBytes);
}

void generatePin(Platform& platform, char out[kPinDigits + 1]) {
    uint8_t r[4];
    platform.randomBytes(r, sizeof(r));
    uint32_t v = static_cast<uint32_t>(r[0]) | (static_cast<uint32_t>(r[1]) << 8) | (static_cast<uint32_t>(r[2]) << 16) |
                 (static_cast<uint32_t>(r[3]) << 24);
    v %= 1000000u;
    for (int i = static_cast<int>(kPinDigits) - 1; i >= 0; i--) {
        out[i] = static_cast<char>('0' + (v % 10));
        v /= 10;
    }
    out[kPinDigits] = 0;
}

void createCredentials(Platform& platform, const char* pin, Credentials& out) {
    platform.randomBytes(out.salt, kSaltBytes);
    deriveKeyFromPin(pin, strlen(pin), out.salt, out.key);
    out.valid = true;
}

}
