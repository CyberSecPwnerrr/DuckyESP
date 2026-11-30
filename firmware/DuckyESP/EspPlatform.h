#pragma once

#include <stddef.h>
#include <stdint.h>

#include "esp_random.h"

#include "BleManager.h"
#include "Config.h"
#include "DeviceConfig.h"
#include "HidKeyboardManager.h"
#include "OutputRouter.h"
#include "Platform.h"

class EspPlatform : public duckyesp::Platform {
public:
    EspPlatform(HidKeyboardManager& hid, duckyesp::OutputRouter& router)
        : hid_(hid), router_(router), ble_(nullptr), config_(nullptr) {}

    void attachBle(BleManager* ble) { ble_ = ble; }
    void attachConfig(const duckyesp::DeviceConfig* config) { config_ = config; }

    void randomBytes(uint8_t* out, size_t len) override { esp_fill_random(out, len); }
    bool usbReady() const override {
        if (config_ != nullptr && config_->outputMode == duckyesp::kOutputModeBle) {
            return ble_ != nullptr && ble_->hostConnected();
        }
        return hid_.usbReady();
    }
    uint8_t batteryPercent() const override { return 255; }
    void onConfigChanged(const duckyesp::DeviceConfig& config) override {
        router_.setMode(config.outputMode);
        if (ble_ != nullptr) {
            ble_->applyConfig();
        }
    }
    size_t listHosts(duckyesp::HostInfo* out, size_t capacity) override {
        return ble_ != nullptr ? ble_->listHosts(out, capacity) : 0;
    }
    bool kickHost(const uint8_t address[6]) override { return ble_ != nullptr && ble_->kickHost(address); }
    size_t kickAllHosts() override { return ble_ != nullptr ? ble_->kickAllHosts() : 0; }

private:
    HidKeyboardManager& hid_;
    duckyesp::OutputRouter& router_;
    BleManager* ble_;
    const duckyesp::DeviceConfig* config_;
};
