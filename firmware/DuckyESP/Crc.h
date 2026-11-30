#pragma once

#include <stddef.h>
#include <stdint.h>

namespace duckyesp {

uint16_t crc16Ccitt(const uint8_t* data, size_t len);
uint32_t crc32Ieee(const uint8_t* data, size_t len);

}
