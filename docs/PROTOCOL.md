# DuckyESP BLE protocol v1

Transport: one GATT service, `d5c70001-6b3e-4c0a-9a53-4d7e5e2f0001`.

| Characteristic | UUID suffix | Direction | Properties |
| --- | --- | --- | --- |
| RX | `d5c70002-…` | phone → device | write, write without response |
| TX | `d5c70003-…` | device → phone | notify |

The phone requests MTU 247. Frames never exceed 240 bytes.

## Frame

All integers are little-endian.

| Offset | Size | Field |
| --- | --- | --- |
| 0 | 1 | magic `0xD5` |
| 1 | 1 | version `0x01` |
| 2 | 1 | opcode |
| 3 | 1 | sequence (echoed in the response) |
| 4 | 2 | payload length |
| 6 | n | payload |
| 6+n | 2 | CRC16-CCITT (poly 0x1021, init 0xFFFF) over bytes 0..6+n-1 |

Golden vector: opcode 0x03, seq 0x07, payload `01 02 03` encodes to `d5 01 03 07 03 00 01 02 03 d8 04`. Both the firmware tests and the Kotlin tests check it.

## Opcodes

Requests: HELLO 0x01, AUTH 0x02, GET_INFO 0x03, GET_STATUS 0x04, SCRIPT_BEGIN 0x10, SCRIPT_CHUNK 0x11, SCRIPT_END 0x12, SCRIPT_CANCEL 0x13, SCRIPT_VALIDATE 0x14, START 0x20, PAUSE 0x21, RESUME 0x22, STOP 0x23, ABORT 0x24, SET_CONFIG 0x30, SET_PIN 0x31, GET_HOSTS 0x40, KICK 0x41, KICK_ALL 0x42.

Responses: HELLO_RSP 0x81, AUTH_RSP 0x82, INFO 0x83, STATUS 0x84 (also pushed unsolicited), HOSTS 0x85, BEGIN_ACK 0x90, CHUNK_ACK 0x91, END_RSP 0x92, VALIDATE_RSP 0x94, ACK 0xFE, ERROR 0xFF.

## Authentication

Only HELLO is accepted before authentication.

1. Phone sends HELLO. Device returns protocol version, max frame, a 16-byte salt, a 16-byte server nonce and the remaining lockout seconds.
2. Phone derives `key = PBKDF2-HMAC-SHA256(PIN, salt, 10000 iterations, 32 bytes)`.
3. Phone sends AUTH with a client nonce and `HMAC(key, "C" || serverNonce || clientNonce)`.
4. Device verifies and answers with `HMAC(key, "S" || clientNonce || serverNonce)` so the phone can verify the device too.
5. After 5 consecutive failures the device refuses further attempts for 30 seconds. The lockout is persisted.

The phone stores only the derived key and salt, encrypted with an Android Keystore AES-GCM key. The BLE link itself is not encrypted; a passive radio observer sees script content. This is a documented limitation.

## Changing the PIN

SET_PIN carries a new salt and the new derived key XORed with a session pad, `HMAC(oldKey, "P" || serverNonce || clientNonce)`, so the key is never sent in clear. The phone updates its stored credentials after the device acknowledges.

## Script transfer

Stop-and-wait. SCRIPT_BEGIN carries total length, CRC32 of the whole script, layout, typing delay and chunk size. Each SCRIPT_CHUNK carries an index and data; CHUNK_ACK returns the next expected index. SCRIPT_END triggers whole-script CRC32 verification and device-side parsing/validation. A failure returns up to 8 issues (line, script error code). The device rejects START unless a validated script is loaded.

## Output modes and hosts

Config keys for SET_CONFIG (key, length, value): LAYOUT 1, TYPING_DELAY 2, NAME 3, CONNECTION_BEHAVIOR 4, START_DELAY 5, ABORT_ON_ERROR 6, STOP_ON_DISCONNECT 7, OUTPUT_MODE 8 (1 byte: 0 USB, 1 BLE keyboard), BLE_NAME 9 (1 to 20 characters: letters, digits, space, `_`, `-`). Mode and name changes are refused while a script is running or being received.

INFO ends with the device name, then one byte output mode, then the BLE name as a length-prefixed string.

In USB mode the script is typed through the USB cable. In BLE mode the device advertises the BLE name as a Bluetooth keyboard (HID over GATT, appearance 0x03C1) next to the control service. The first connection that writes to the RX characteristic becomes the controller; every other connection is a host. At most 2 links exist in BLE mode (controller plus one host). A script runs only while a host is connected and aborts if the host drops.

GET_HOSTS returns: u8 mode, u8 count, then per host 6 address bytes and a u32 connected-seconds value. KICK takes the 6 address bytes, disconnects that host, removes its bond and refuses the address for 120 seconds. KICK_ALL does the same for all hosts. Both answer ACK; KICK on an unknown address answers ERROR invalid parameter.

## Execution states

0 IDLE, 1 READY, 2 RUNNING, 3 PAUSED, 4 COMPLETED, 5 STOPPED, 6 ABORTED, 7 ERROR, 8 RECEIVING.

ABORT, and the physical abort button, release all keys immediately and take priority over any queued typing.

## Script language

`REM`, `STRING`, `STRINGLN`, `DELAY ms`, `REPEAT n`, named keys (ENTER, ESC, TAB, SPACE, F1-F12, arrows, HOME, END, PAGEUP, PAGEDOWN, DELETE, INSERT, BACKSPACE, CAPSLOCK, MENU), and modifier combinations (`CTRL`, `SHIFT`, `ALT`, `GUI` followed by a key).
