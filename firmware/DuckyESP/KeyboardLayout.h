#pragma once

#include <stddef.h>
#include <stdint.h>

namespace duckyesp {

enum class Layout : uint8_t { EN = 0, DE = 1, GB = 2, FR = 3, ES = 4, IT = 5 };

constexpr uint8_t kModLeftCtrl = 0x01;
constexpr uint8_t kModLeftShift = 0x02;
constexpr uint8_t kModLeftAlt = 0x04;
constexpr uint8_t kModLeftGui = 0x08;
constexpr uint8_t kModAltGr = 0x40;

struct KeyStroke {
    uint8_t modifiers;
    uint8_t usage;
    bool dead;
};

bool layoutFromId(uint8_t id, Layout& out);

bool lookupKey(Layout layout, uint32_t codePoint, KeyStroke& out);

}
