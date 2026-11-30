#pragma once

#include <stdint.h>

#include <atomic>

#include "ButtonDebouncer.h"
#include "DeviceStateManager.h"

class ButtonMonitor {
public:
    explicit ButtonMonitor(duckyesp::DeviceStateManager& device);

    void begin();
    bool heldAtBoot(uint32_t holdMs);
    bool consumePress();

private:
    static void taskEntry(void* arg);
    void run();
    bool readPressed() const;

    duckyesp::DeviceStateManager& device_;
    duckyesp::ButtonDebouncer debouncer_;
    std::atomic<bool> pressEvent_;
};
