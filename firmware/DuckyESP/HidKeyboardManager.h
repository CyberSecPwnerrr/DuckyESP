#pragma once

#include <stdint.h>

#include <atomic>

#include "HidSink.h"
#include "USB.h"
#include "USBHIDKeyboard.h"

class HidKeyboardManager : public duckyesp::HidSink {
public:
    HidKeyboardManager();

    void begin();

    bool sendReport(uint8_t modifiers, const uint8_t keys[6]) override;
    void releaseAll() override;
    bool blocked() const override { return blocked_.load(); }
    void block() override { blocked_.store(true); }
    void unblock() override { blocked_.store(false); }

    bool usbReady() const { return usbReady_.load(); }

private:
    static void onUsbEvent(void* arg, esp_event_base_t base, int32_t id, void* data);

    USBHIDKeyboard keyboard_;
    std::atomic<bool> blocked_;
    std::atomic<bool> usbReady_;
    static HidKeyboardManager* instance_;
};
