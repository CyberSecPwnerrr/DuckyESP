#include "KeyboardLayout.h"

#include "LayoutTables.h"

namespace duckyesp {

bool layoutFromId(uint8_t id, Layout& out) {
    if (id > static_cast<uint8_t>(Layout::IT)) {
        return false;
    }
    out = static_cast<Layout>(id);
    return true;
}

bool lookupKey(Layout layout, uint32_t codePoint, KeyStroke& out) {
    const LayoutEntry* table = kEnTable;
    size_t hi = kEnTableSize;
    switch (layout) {
        case Layout::DE:
            table = kDeTable;
            hi = kDeTableSize;
            break;
        case Layout::GB:
            table = kGbTable;
            hi = kGbTableSize;
            break;
        case Layout::FR:
            table = kFrTable;
            hi = kFrTableSize;
            break;
        case Layout::ES:
            table = kEsTable;
            hi = kEsTableSize;
            break;
        case Layout::IT:
            table = kItTable;
            hi = kItTableSize;
            break;
        default:
            break;
    }
    size_t lo = 0;
    while (lo < hi) {
        size_t mid = lo + (hi - lo) / 2;
        if (table[mid].codePoint == codePoint) {
            out.modifiers = table[mid].modifiers;
            out.usage = table[mid].usage;
            out.dead = table[mid].dead != 0;
            return true;
        }
        if (table[mid].codePoint < codePoint) {
            lo = mid + 1;
        } else {
            hi = mid;
        }
    }
    return false;
}

}
