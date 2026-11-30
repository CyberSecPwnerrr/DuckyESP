#include "HidKeyboardManager.h"
#include <string.h>

#if SOC_USB_OTG_SUPPORTED && CONFIG_TINYUSB_ENABLED
#include "tusb.h"
#endif

HidKeyboardManager* HidKeyboardManager::instance_ = nullptr;

HidKeyboardManager::HidKeyboardManager() : blocked_(false), usbReady_(false) {}

void HidKeyboardManager::onUsbEvent(void* arg, esp_event_base_t base, int32_t id, void* data) {
    (void)arg;
    (void)base;
    (void)data;
    HidKeyboardManager* self = instance_;
    if (self == nullptr) {
        return;
    }
    switch (id) {
        case ARDUINO_USB_STARTED_EVENT:
        case ARDUINO_USB_RESUME_EVENT:
            self->usbReady_.store(true);
            break;
        case ARDUINO_USB_STOPPED_EVENT:
        case ARDUINO_USB_SUSPEND_EVENT:
            self->usbReady_.store(false);
            break;
        default:
            break;
    }
}

void HidKeyboardManager::begin() {
    instance_ = this;
    USB.manufacturerName("DuckyESP");
    USB.productName("DuckyESP Keyboard");
    USB.onEvent(onUsbEvent);
    keyboard_.begin();
    USB.begin();
#if SOC_USB_OTG_SUPPORTED && CONFIG_TINYUSB_ENABLED
    if ((bool)USB || tud_mounted()) {
        usbReady_.store(true);
    }
#endif
}

bool HidKeyboardManager::usbReady() const {
#if SOC_USB_OTG_SUPPORTED && CONFIG_TINYUSB_ENABLED
    if ((bool)USB || tud_mounted()) {
        return true;
    }
#endif
    return usbReady_.load();
}

bool HidKeyboardManager::sendReport(uint8_t modifiers, const uint8_t keys[6]) {
    if (blocked_.load()) {
        return false;
    }
#if SOC_USB_OTG_SUPPORTED && CONFIG_TINYUSB_ENABLED
    if (tud_suspended()) {
        tud_remote_wakeup();
    }
#endif
    KeyReport report;
    memset(&report, 0, sizeof(report));
    report.modifiers = modifiers;
    memcpy(report.keys, keys, 6);
    keyboard_.sendReport(&report);
    return true;
}

void HidKeyboardManager::releaseAll() {
    KeyReport report;
    memset(&report, 0, sizeof(report));
    keyboard_.sendReport(&report);
}
