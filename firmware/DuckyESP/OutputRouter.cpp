#include "OutputRouter.h"

#include "Config.h"

namespace duckyesp {

OutputRouter::OutputRouter(HidSink& usb, HidSink& ble) : usb_(usb), ble_(ble), mode_(kOutputModeUsb) {}

HidSink& OutputRouter::active() const {
    return mode_ == kOutputModeBle ? ble_ : usb_;
}

void OutputRouter::setMode(uint8_t mode) {
    uint8_t next = mode == kOutputModeBle ? kOutputModeBle : kOutputModeUsb;
    if (next == mode_) {
        return;
    }
    usb_.releaseAll();
    ble_.releaseAll();
    mode_ = next;
}

bool OutputRouter::sendReport(uint8_t modifiers, const uint8_t keys[6]) {
    return active().sendReport(modifiers, keys);
}

void OutputRouter::releaseAll() {
    active().releaseAll();
}

bool OutputRouter::blocked() const {
    return usb_.blocked() || ble_.blocked();
}

void OutputRouter::block() {
    usb_.block();
    ble_.block();
}

void OutputRouter::unblock() {
    usb_.unblock();
    ble_.unblock();
}

}
