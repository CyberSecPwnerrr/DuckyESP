#pragma once

#include <stdint.h>

#include <atomic>

#include "HidSink.h"

class BleManager;

class BleKeyboardSink : public duckyesp::HidSink {
public:
    BleKeyboardSink();

    void attach(BleManager* ble) { ble_ = ble; }

    bool sendReport(uint8_t modifiers, const uint8_t keys[6]) override;
    void releaseAll() override;
    bool blocked() const override { return blocked_.load(); }
    void block() override { blocked_.store(true); }
    void unblock() override { blocked_.store(false); }

private:
    BleManager* ble_;
    std::atomic<bool> blocked_;
};
