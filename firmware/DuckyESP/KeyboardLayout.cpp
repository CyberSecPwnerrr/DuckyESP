#include "KeyboardLayout.h"

#include "LayoutTables.h"

namespace duckyesp {

bool layoutFromId(uint8_t id, Layout& out) {
    if (id == static_cast<uint8_t>(Layout::EN)) {
        out = Layout::EN;
        return true;
    }
    if (id == static_cast<uint8_t>(Layout::DE)) {
        out = Layout::DE;
        return true;
    }
    return false;
}

bool lookupKey(Layout layout, uint32_t codePoint, KeyStroke& out) {
    const LayoutEntry* table = layout == Layout::DE ? kDeTable : kEnTable;
    size_t lo = 0;
    size_t hi = layout == Layout::DE ? kDeTableSize : kEnTableSize;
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
