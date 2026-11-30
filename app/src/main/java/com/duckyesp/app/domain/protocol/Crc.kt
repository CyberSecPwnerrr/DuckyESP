package com.duckyesp.app.domain.protocol

import java.util.zip.CRC32

object Crc {
    fun crc16Ccitt(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int {
        var crc = 0xFFFF
        for (i in offset until offset + length) {
            crc = crc xor ((data[i].toInt() and 0xFF) shl 8)
            repeat(8) {
                crc = if (crc and 0x8000 != 0) ((crc shl 1) xor 0x1021) and 0xFFFF else (crc shl 1) and 0xFFFF
            }
        }
        return crc
    }

    fun crc32(data: ByteArray): Long {
        val c = CRC32()
        c.update(data, 0, data.size)
        return c.value
    }
}
