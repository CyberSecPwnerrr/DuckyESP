# DuckyESP

<p align="center">
  <strong>Wireless Keyboard Automation & Script Runner for ESP32-S3 with Android Companion App</strong>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-ESP32--S3-red.svg" alt="Platform">
  <img src="https://img.shields.io/badge/USB-Native%20HID-blue.svg" alt="USB Native HID">
  <img src="https://img.shields.io/badge/Bluetooth-BLE%20HID%20Keyboard-orange.svg" alt="BLE Keyboard">
  <img src="https://img.shields.io/badge/Android-Companion%20App-green.svg" alt="Android App">
  <img src="https://img.shields.io/badge/License-MIT-lightgrey.svg" alt="License">
</p>

---

## Overview

**DuckyESP** is a keyboard automation system powered by an **ESP32-S3** microcontroller and an **Android companion app**.

The phone connects to the ESP32-S3 over encrypted Bluetooth Low Energy (BLE) to write, store, syntax-check, and trigger DuckyScript files. Keystrokes are executed on target computers via:
1. **USB Native HID**: The ESP32-S3 connects as a native physical USB keyboard through its USB-OTG port.
2. **Bluetooth Keyboard (BLE HID)**: The ESP32-S3 advertises as a standalone wireless Bluetooth keyboard (HOGP, appearance `0x03C1`, service `0x1812`), pairing with any PC, Mac, tablet, or smartphone.

---

## Ready-to-Use Releases

Pre-compiled binaries are included directly in the [`releases/`](./releases) directory:

| Component | File Path | Description |
| :--- | :--- | :--- |
| **Android App** | [`releases/DuckyESP.apk`](./releases/DuckyESP.apk) | Ready to install on Android 8.0+ devices |
| **Firmware** | [`releases/firmware-esp32s3.bin`](./releases/firmware-esp32s3.bin) | Compiled firmware binary for ESP32-S3 |
| **Bootloader** | [`releases/bootloader.bin`](./releases/bootloader.bin) | ESP32-S3 bootloader binary |
| **Partitions** | [`releases/partitions.bin`](./releases/partitions.bin) | Partition table binary |

---

## Features

- **Dual Output Modes**:
  - **USB Mode**: Keystrokes injected directly over physical USB-OTG cable.
  - **Bluetooth Mode**: Standard BLE HID keyboard emulation with full multi-host connection management and remote host kick functionality.
- **PIN Protected Pairing**:
  - Cryptographic authentication with PBKDF2-HMAC-SHA256 and AES-GCM credential storage on the Android Keystore.
- **Hardware Abort Switch**:
  - Immediate physical failsafe switch on GPIO 4 halts execution and releases all keys instantaneously.
- **Rich Android App**:
  - Full-featured script editor with syntax highlighting, undo/redo, search, and pre-execution validation.
  - Live execution controls (Start, Pause, Resume, Stop, Abort) with progress and elapsed time monitoring.
  - Multi-layout typing support (EN-US and DE-DE).

---

## Hardware Setup

### Recommended Board
- Any **ESP32-S3 Dev Board** featuring native USB (e.g., ESP32-S3-DevKitC-1, Waveshare ESP32-S3, Freenove ESP32-S3).

### Connections
- **Native USB Port (GPIO 19/20)**: Plug into the target PC for USB HID output.
- **UART / COM Port**: Used for flashing firmware and reading serial console logs (115200 baud).
- **Abort Button (Optional but recommended)**: Wire a momentary tactile push button between **GPIO 4** and **GND**.

```
[ ESP32-S3 ]
  ├── Native USB (OTG) ─── Target PC (USB Keyboard Output)
  ├── UART / COM USB  ─── Host PC (Firmware Flashing / Logs)
  └── GPIO 4 ──────── Push Button ──────── GND (Emergency Abort)
```

---

## Quick Start Guide

### 1. Flash the ESP32-S3 Firmware

#### Option A: One-Click Python Flasher (Recommended)
Connect your ESP32-S3 via the UART port, then run:

```bash
python flash_firmware.py
```

- Select your board's COM port in the graphical interface.
- Click **Compile and flash**.
- Click **Show PIN (serial monitor)** to read your 6-digit device pairing PIN.

*CLI shortcut:*
```bash
python flash_firmware.py --port COM5
```

#### Option B: Arduino IDE 2.x
1. Install the **esp32 by Espressif** board package (version 3.x).
2. Configure board options:
   - **Board**: `ESP32S3 Dev Module`
   - **USB Mode**: `USB-OTG (TinyUSB)`
   - **USB CDC On Boot**: `Disabled`
   - **Upload Mode**: `UART0 / Hardware CDC`
   - **Partition Scheme**: `Default 4MB with spiffs` (or any with NVS)
3. Open `firmware/DuckyESP/DuckyESP.ino` and upload.
4. Open the Serial Monitor at **115200 baud** to view the initial 6-digit pairing PIN.

---

### 2. Install the Android App

1. Copy [`releases/DuckyESP.apk`](./releases/DuckyESP.apk) to your Android phone or install via ADB:
   ```bash
   adb install -r releases/DuckyESP.apk
   ```
2. Open **DuckyESP** and grant the requested Bluetooth permissions.
3. In the app, navigate to **Device**, tap **Scan**, and select **DuckyESP**.
4. Enter the 6-digit pairing PIN displayed in the serial monitor.

---

### 3. Running Scripts

#### USB Mode
1. In the app Home screen, select **USB** under Output.
2. Select your script from the **Scripts** tab.
3. Plug the ESP32-S3 native USB port into the target computer.
4. When the indicator turns green ("USB keyboard ready"), press **Start**.

#### Bluetooth Keyboard Mode
1. In the app Home screen, select **Bluetooth** under Output.
2. Enter your desired keyboard name (e.g., `DuckyESP Keyboard`) and tap **Apply name**.
3. On the target computer, open Bluetooth settings and pair with the device.
4. When the host computer appears in the app under **Connected computers**, tap **Start**.
5. Use the **Kick** button in the app at any time to remove the computer's pairing.

---

## Supported DuckyScript Syntax

| Command | Syntax | Description |
| :--- | :--- | :--- |
| `REM` | `REM Comment line` | Comment (ignored during execution) |
| `STRING` | `STRING text to type` | Types text using active keyboard layout |
| `STRINGLN` | `STRINGLN text with enter` | Types text followed by Enter |
| `DELAY` | `DELAY 500` | Pauses execution for specified milliseconds |
| `REPEAT` | `REPEAT 5` | Repeats the preceding command `n` times |
| Special Keys | `ENTER`, `ESCAPE`, `TAB`, `SPACE`, `BACKSPACE`, `DELETE`, `HOME`, `END`, `PAGEUP`, `PAGEDOWN`, `INSERT`, `CAPSLOCK`, `MENU`, `APP` | Press single key |
| Arrow Keys | `UP`, `DOWN`, `LEFT`, `RIGHT` | Navigation arrows |
| Function Keys | `F1` - `F12` | Function keys |
| Modifiers | `CTRL`, `SHIFT`, `ALT`, `GUI` / `WINDOWS` | Combine with keys (e.g., `GUI r`, `CTRL ALT DELETE`) |

---

## Building from Source

### Firmware (PlatformIO)
```bash
cd firmware
python -m platformio run -e esp32-s3
```

### Android Companion App (Gradle)
```bash
./gradlew assembleDebug
```
The output APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

Unit tests:
```bash
./gradlew testDebugUnitTest
```

---

## Repository Structure

```
Github/
├── app/                  # Android application source code (Kotlin, Jetpack Compose)
├── firmware/             # ESP32-S3 firmware source code (C++ / Arduino / TinyUSB / NimBLE)
│   ├── DuckyESP/         # Main firmware sketch and modules
│   └── platformio.ini    # PlatformIO build configuration
├── docs/                 # Technical documentation & protocol specifications
│   └── PROTOCOL.md       # BLE GATT protocol specification
├── gradle/               # Gradle wrapper and dependency catalog
├── releases/             # Pre-compiled binaries ready for flashing and installation
│   ├── DuckyESP.apk      # Compiled Android app
│   ├── firmware-esp32s3.bin  # Compiled ESP32-S3 firmware
│   ├── bootloader.bin    # ESP32-S3 bootloader
│   └── partitions.bin    # ESP32-S3 partition table
├── tools/                # Helper tools and layout generator scripts
├── flash_firmware.py     # Graphical and CLI firmware flashing utility
├── build.gradle.kts      # Android root build script
├── settings.gradle.kts   # Android settings script
└── README.md             # Project documentation
```

---

## Security & Ethics

This project is intended strictly for authorized hardware testing, accessibility assistance, and automation on systems you own or have explicit authorization to test. Always disconnect the device when not in use.
