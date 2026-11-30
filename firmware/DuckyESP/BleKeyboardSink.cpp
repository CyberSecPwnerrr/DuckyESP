#include "BleKeyboardSink.h"

#include <string.h>

#include "BleManager.h"

BleKeyboardSink::BleKeyboardSink() : ble_(nullptr), blocked_(false) {}

bool BleKeyboardSink::sendReport(uint8_t modifiers, const uint8_t keys[6]) {
    if (blocked_.load() || ble_ == nullptr) {
        return false;
    }
    uint8_t report[8];
    report[0] = modifiers;
    report[1] = 0;
    memcpy(report + 2, keys, 6);
    return ble_->sendHidReport(report);
}

void BleKeyboardSink::releaseAll() {
    if (ble_ == nullptr) {
        return;
    }
    uint8_t report[8];
    memset(report, 0, sizeof(report));
    ble_->sendHidReport(report);
}
