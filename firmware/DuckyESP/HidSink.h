#pragma once

#include <stddef.h>
#include <stdint.h>

namespace duckyesp {

class HidSink {
public:
    virtual ~HidSink() {}
    virtual bool sendReport(uint8_t modifiers, const uint8_t keys[6]) = 0;
    virtual void releaseAll() = 0;
    virtual bool blocked() const = 0;
    virtual void block() = 0;
    virtual void unblock() = 0;
};

}
