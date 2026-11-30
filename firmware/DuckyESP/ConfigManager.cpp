#include "ConfigManager.h"

#include <string.h>

namespace {

constexpr const char* kNamespace = "duckyesp";

}

bool ConfigManager::begin() {
    ready_ = prefs_.begin(kNamespace, false);
    return ready_;
}

void ConfigManager::clearCredentials() {
    if (!ready_) {
        return;
    }
    prefs_.remove("salt");
    prefs_.remove("key");
}

bool ConfigManager::loadConfig(duckyesp::DeviceConfig& config) {
    if (!ready_ || !prefs_.isKey("layout")) {
        return false;
    }
    duckyesp::DeviceConfig loaded;
    duckyesp::setDefaultConfig(loaded);
    uint8_t layout = prefs_.getUChar("layout", loaded.layout);
    uint16_t typing = prefs_.getUShort("tdelay", loaded.typingDelayMs);
    uint16_t start = prefs_.getUShort("sdelay", loaded.startDelayMs);
    uint8_t conn = prefs_.getUChar("conn", loaded.connectionBehavior);
    uint8_t abortOnError = prefs_.getUChar("abort", loaded.abortOnError ? 1 : 0);
    uint8_t stopOnDisconnect = prefs_.getUChar("stopdc", loaded.stopOnDisconnect ? 1 : 0);
    String name = prefs_.getString("name", loaded.name);
    uint8_t outputMode = prefs_.getUChar("omode", loaded.outputMode);
    String bleName = prefs_.getString("bname", loaded.bleName);

    uint8_t typingBytes[2] = {static_cast<uint8_t>(typing & 0xFF), static_cast<uint8_t>(typing >> 8)};
    uint8_t startBytes[2] = {static_cast<uint8_t>(start & 0xFF), static_cast<uint8_t>(start >> 8)};
    duckyesp::applyConfigItem(loaded, duckyesp::CFG_LAYOUT, &layout, 1);
    duckyesp::applyConfigItem(loaded, duckyesp::CFG_TYPING_DELAY, typingBytes, 2);
    duckyesp::applyConfigItem(loaded, duckyesp::CFG_START_DELAY, startBytes, 2);
    duckyesp::applyConfigItem(loaded, duckyesp::CFG_CONNECTION_BEHAVIOR, &conn, 1);
    duckyesp::applyConfigItem(loaded, duckyesp::CFG_ABORT_ON_ERROR, &abortOnError, 1);
    duckyesp::applyConfigItem(loaded, duckyesp::CFG_STOP_ON_DISCONNECT, &stopOnDisconnect, 1);
    duckyesp::applyConfigItem(loaded, duckyesp::CFG_NAME, reinterpret_cast<const uint8_t*>(name.c_str()), name.length());
    duckyesp::applyConfigItem(loaded, duckyesp::CFG_OUTPUT_MODE, &outputMode, 1);
    duckyesp::applyConfigItem(loaded, duckyesp::CFG_BLE_NAME, reinterpret_cast<const uint8_t*>(bleName.c_str()), bleName.length());
    config = loaded;
    return true;
}

bool ConfigManager::saveConfig(const duckyesp::DeviceConfig& config) {
    if (!ready_) {
        return false;
    }
    bool ok = true;
    ok &= prefs_.putUChar("layout", config.layout) == 1;
    ok &= prefs_.putUShort("tdelay", config.typingDelayMs) == 2;
    ok &= prefs_.putUShort("sdelay", config.startDelayMs) == 2;
    ok &= prefs_.putUChar("conn", config.connectionBehavior) == 1;
    ok &= prefs_.putUChar("abort", config.abortOnError ? 1 : 0) == 1;
    ok &= prefs_.putUChar("stopdc", config.stopOnDisconnect ? 1 : 0) == 1;
    ok &= prefs_.putString("name", config.name) > 0;
    ok &= prefs_.putUChar("omode", config.outputMode) == 1;
    ok &= prefs_.putString("bname", config.bleName) > 0;
    return ok;
}

bool ConfigManager::loadCredentials(duckyesp::Credentials& credentials) {
    if (!ready_) {
        return false;
    }
    if (prefs_.getBytesLength("salt") != duckyesp::kSaltBytes || prefs_.getBytesLength("key") != duckyesp::kKeyBytes) {
        return false;
    }
    prefs_.getBytes("salt", credentials.salt, duckyesp::kSaltBytes);
    prefs_.getBytes("key", credentials.key, duckyesp::kKeyBytes);
    credentials.valid = true;
    return true;
}

bool ConfigManager::saveCredentials(const duckyesp::Credentials& credentials) {
    if (!ready_ || !credentials.valid) {
        return false;
    }
    bool ok = prefs_.putBytes("salt", credentials.salt, duckyesp::kSaltBytes) == duckyesp::kSaltBytes;
    ok &= prefs_.putBytes("key", credentials.key, duckyesp::kKeyBytes) == duckyesp::kKeyBytes;
    return ok;
}
