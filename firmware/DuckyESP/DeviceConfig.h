#pragma once

#include <stddef.h>
#include <stdint.h>

#include "Config.h"
#include "Platform.h"
#include "Protocol.h"

namespace duckyesp {

struct DeviceConfig {
    uint8_t layout;
    uint16_t typingDelayMs;
    uint16_t startDelayMs;
    uint8_t connectionBehavior;
    bool abortOnError;
    bool stopOnDisconnect;
    char name[kMaxNameLength + 1];
    uint8_t outputMode;
    char bleName[kMaxNameLength + 1];
};

struct Credentials {
    bool valid;
    uint8_t salt[kSaltBytes];
    uint8_t key[kKeyBytes];
};

void setDefaultConfig(DeviceConfig& config);

bool isValidDeviceName(const char* name, size_t len);

ErrorCode applyConfigItem(DeviceConfig& config, uint8_t key, const uint8_t* value, size_t len);

void deriveKeyFromPin(const char* pin, size_t pinLen, const uint8_t* salt, uint8_t* keyOut);

void generatePin(Platform& platform, char out[kPinDigits + 1]);

void createCredentials(Platform& platform, const char* pin, Credentials& out);

class ConfigStore {
public:
    virtual ~ConfigStore() {}
    virtual bool loadConfig(DeviceConfig& config) = 0;
    virtual bool saveConfig(const DeviceConfig& config) = 0;
    virtual bool loadCredentials(Credentials& credentials) = 0;
    virtual bool saveCredentials(const Credentials& credentials) = 0;
};

}
