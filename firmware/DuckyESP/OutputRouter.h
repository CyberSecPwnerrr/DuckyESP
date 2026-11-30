#pragma once

#include <stddef.h>
#include <stdint.h>

#include "HidSink.h"

namespace duckyesp {

class OutputRouter : public HidSink {
public:
    OutputRouter(HidSink& usb, HidSink& ble);

    void setMode(uint8_t mode);
    uint8_t mode() const { return mode_; }

    bool sendReport(uint8_t modifiers, const uint8_t keys[6]) override;
    void releaseAll() override;
    bool blocked() const override;
    void block() override;
    void unblock() override;

private:
    HidSink& active() const;

    HidSink& usb_;
    HidSink& ble_;
    volatile uint8_t mode_;
};

}
