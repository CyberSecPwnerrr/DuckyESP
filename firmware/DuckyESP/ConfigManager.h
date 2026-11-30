#pragma once

#include <Preferences.h>

#include "DeviceConfig.h"

class ConfigManager : public duckyesp::ConfigStore {
public:
    bool begin();
    void clearCredentials();

    bool loadConfig(duckyesp::DeviceConfig& config) override;
    bool saveConfig(const duckyesp::DeviceConfig& config) override;
    bool loadCredentials(duckyesp::Credentials& credentials) override;
    bool saveCredentials(const duckyesp::Credentials& credentials) override;

private:
    Preferences prefs_;
    bool ready_ = false;
};
