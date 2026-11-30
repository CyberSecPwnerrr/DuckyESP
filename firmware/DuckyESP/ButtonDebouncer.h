#pragma once

#include <stdint.h>

namespace duckyesp {

class ButtonDebouncer {
public:
    enum class Event : uint8_t { None, Pressed, Released };

    explicit ButtonDebouncer(uint8_t stableSamples) : required_(stableSamples == 0 ? 1 : stableSamples), counter_(0), pressed_(false), pressedAt_(0) {}

    Event update(bool rawPressed, uint32_t nowMs);
    bool pressed() const { return pressed_; }
    uint32_t heldMs(uint32_t nowMs) const { return pressed_ ? nowMs - pressedAt_ : 0; }

private:
    uint8_t required_;
    uint8_t counter_;
    bool pressed_;
    uint32_t pressedAt_;
};

}
