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
extern const LayoutEntry kGbTable[];
extern const LayoutEntry kFrTable[];
extern const LayoutEntry kEsTable[];
extern const LayoutEntry kItTable[];
extern const size_t kEnTableSize;
extern const size_t kDeTableSize;
extern const size_t kGbTableSize;
extern const size_t kFrTableSize;
extern const size_t kEsTableSize;
extern const size_t kItTableSize;

}
