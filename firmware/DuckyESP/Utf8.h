#pragma once

#include <stddef.h>
#include <stdint.h>

namespace duckyesp {

size_t decodeUtf8(const char* s, size_t len, uint32_t& codePoint);

}
