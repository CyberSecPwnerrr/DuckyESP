#include "ButtonDebouncer.h"

namespace duckyesp {

ButtonDebouncer::Event ButtonDebouncer::update(bool rawPressed, uint32_t nowMs) {
    if (rawPressed == pressed_) {
        counter_ = 0;
        return Event::None;
    }
    counter_++;
    if (counter_ < required_) {
        return Event::None;
    }
    counter_ = 0;
    pressed_ = rawPressed;
    if (pressed_) {
        pressedAt_ = nowMs;
        return Event::Pressed;
    }
    return Event::Released;
}

}
