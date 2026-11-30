#pragma once

#include <stddef.h>
#include <stdint.h>

namespace duckyesp {

struct DeviceConfig;

struct HostInfo {
    uint8_t address[6];
    uint32_t connectedMs;
};

class Platform {
public:
    virtual ~Platform() {}
    virtual void randomBytes(uint8_t* out, size_t len) = 0;
    virtual bool usbReady() const = 0;
    virtual uint8_t batteryPercent() const = 0;
    virtual void onConfigChanged(const DeviceConfig& config) = 0;
    virtual size_t listHosts(HostInfo* out, size_t capacity) = 0;
    virtual bool kickHost(const uint8_t address[6]) = 0;
    virtual size_t kickAllHosts() = 0;
};

class Responder {
public:
    virtual ~Responder() {}
    virtual bool send(const uint8_t* frame, size_t len) = 0;
};

}
