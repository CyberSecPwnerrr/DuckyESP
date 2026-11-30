#pragma once

#include <stddef.h>
#include <stdint.h>

namespace duckyesp {

struct LayoutEntry {
    uint32_t codePoint;
    uint8_t modifiers;
    uint8_t usage;
    uint8_t dead;
};

extern const LayoutEntry kEnTable[];
extern const LayoutEntry kDeTable[];
extern const size_t kEnTableSize;
extern const size_t kDeTableSize;

}
