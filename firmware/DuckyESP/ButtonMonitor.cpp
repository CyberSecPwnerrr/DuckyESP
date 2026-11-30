#include "ButtonMonitor.h"

#include <Arduino.h>

#include "Config.h"

ButtonMonitor::ButtonMonitor(duckyesp::DeviceStateManager& device)
    : device_(device), debouncer_(duckyesp::kButtonStableSamples), pressEvent_(false) {}

bool ButtonMonitor::readPressed() const {
    int level = digitalRead(duckyesp::kAbortButtonGpio);
    return duckyesp::kAbortButtonActiveLow ? level == LOW : level == HIGH;
}

void ButtonMonitor::begin() {
    pinMode(duckyesp::kAbortButtonGpio, duckyesp::kAbortButtonActiveLow ? INPUT_PULLUP : INPUT_PULLDOWN);
    xTaskCreate(taskEntry, "abort_button", 2048, this, configMAX_PRIORITIES - 2, nullptr);
}

bool ButtonMonitor::heldAtBoot(uint32_t holdMs) {
    pinMode(duckyesp::kAbortButtonGpio, duckyesp::kAbortButtonActiveLow ? INPUT_PULLUP : INPUT_PULLDOWN);
    delay(50);
    uint32_t start = millis();
    while (readPressed()) {
        if (millis() - start >= holdMs) {
            return true;
        }
        delay(10);
    }
    return false;
}

bool ButtonMonitor::consumePress() {
    return pressEvent_.exchange(false);
}

void ButtonMonitor::taskEntry(void* arg) {
    static_cast<ButtonMonitor*>(arg)->run();
}

void ButtonMonitor::run() {
    for (;;) {
        duckyesp::ButtonDebouncer::Event e = debouncer_.update(readPressed(), millis());
        if (e == duckyesp::ButtonDebouncer::Event::Pressed) {
            device_.abortFromButton();
            pressEvent_.store(true);
        }
        vTaskDelay(pdMS_TO_TICKS(duckyesp::kButtonSamplePeriodMs));
    }
}
