<div align="center">

  <img src="./assets/DuckyESPlogo.png" alt="DuckyESP Logo" width="180">

  <h1>DuckyESP</h1>

  <p><strong>Wireless USB &amp; Bluetooth HID script runner for ESP32-S3</strong></p>
  <p>Write, manage, and run keyboard scripts from your Android phone.</p>

  <p>
    <a href="https://github.com/CyberSecPwnerrr/DuckyESP/releases"><img src="https://img.shields.io/github/v/release/CyberSecPwnerrr/DuckyESP?style=for-the-badge&label=release&color=2ea44f" alt="Latest Release"></a>
    <a href="https://github.com/CyberSecPwnerrr/DuckyESP/stargazers"><img src="https://img.shields.io/github/stars/CyberSecPwnerrr/DuckyESP?style=for-the-badge&logo=github&color=1f2328" alt="GitHub Stars"></a>
    <a href="https://github.com/CyberSecPwnerrr/DuckyESP/releases"><img src="https://img.shields.io/github/downloads/CyberSecPwnerrr/DuckyESP/total?style=for-the-badge&logo=github&color=1f2328" alt="Release Downloads"></a>
    <a href="https://github.com/CyberSecPwnerrr/DuckyESP/network/members"><img src="https://img.shields.io/github/forks/CyberSecPwnerrr/DuckyESP?style=for-the-badge&logo=github&color=1f2328" alt="GitHub Forks"></a>
    <a href="https://github.com/CyberSecPwnerrr/DuckyESP/issues"><img src="https://img.shields.io/github/issues/CyberSecPwnerrr/DuckyESP?style=for-the-badge&logo=github&color=1f2328" alt="GitHub Issues"></a>
  </p>

  <p>
    <img src="https://img.shields.io/badge/ESP32--S3-Firmware-E7352C?style=flat-square" alt="ESP32-S3">
    <img src="https://img.shields.io/badge/USB-Native%20HID-0969DA?style=flat-square" alt="USB Native HID">
    <img src="https://img.shields.io/badge/Bluetooth-BLE%20HID-0082FC?style=flat-square" alt="BLE HID">
    <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square" alt="Android 8.0+">
    <img src="https://img.shields.io/badge/Web%20Flasher-WebSerial-8957E5?style=flat-square" alt="Web Flasher">
  </p>

  <br>

  <img src="./assets/plugin.gif" alt="DuckyESP plugin animation" width="480">

  <p><sub>A compact ESP32-S3-based keyboard scripting setup, managed from Android.</sub></p>

  <p>
    <a href="https://cybersecpwnerrr.github.io/DuckyESP/webflasher/"><strong>Web Flasher</strong></a> ·
    <a href="https://github.com/CyberSecPwnerrr/DuckyESP/releases"><strong>Download</strong></a> ·
    <a href="#quick-setup"><strong>Quick Setup</strong></a> ·
    <a href="#ducky-script-reference"><strong>Script Reference</strong></a>
  </p>

</div>

---

## Overview

DuckyESP turns an **ESP32-S3 board** into a programmable USB and Bluetooth HID keyboard, managed from your Android phone.

Instead of removing a microSD card or editing scripts on a separate computer, connect to the board over Bluetooth and use the companion app to write, validate, save, and control DuckyScript-style scripts.

### Output modes

| Mode | Description |
|---|---|
| **USB HID** | Connect the ESP32-S3's native USB-OTG port to a computer and use it as a keyboard. |
| **Bluetooth BLE HID** | Pair the board as a standard BLE HID keyboard (`0x1812`) with a compatible PC, Mac, tablet, or phone. |

> **Status note:** The Web Flasher remote-control feature is still being worked on. DuckyESP currently targets PCs; phone-as-target support is not implemented.

## Demo

<div align="center">
  <img src="./assets/Demo.gif" alt="DuckyESP application demo" width="720">
  <p><sub>Full 1080p demo: <a href="./assets/Demo.mp4">assets/Demo.mp4</a> · <a href="https://cybersecpwnerrr.github.io/DuckyESP/webflasher/#demo">Watch on the website</a></sub></p>
</div>

## Features

- **USB and Bluetooth HID** — Switch between wired USB-OTG and wireless BLE keyboard mode from the app.
- **Device naming and host control** — Change the advertised Bluetooth name and disconnect paired hosts.
- **PIN-protected pairing** — Pair using a 6-digit PIN, with PBKDF2-HMAC-SHA256 and AES-GCM through Android Keystore.
- **Android companion app** — Edit scripts with syntax highlighting, undo/redo, search, and syntax validation.
- **Script controls** — Start, pause, resume, stop, and abort scripts from the app.
- **Keyboard layouts** — EN-US and DE-DE layout support.
- **Hardware kill switch** — Optional button connected between `GPIO 4` and `GND` to halt a running script and release pressed keys.
- **Browser-based flashing** — Flash supported firmware through WebSerial in a compatible desktop browser.

## Install & Flash

### Option 1 — Web Flasher

Flash the ESP32-S3 from a supported desktop browser without setting up Arduino IDE or PlatformIO.

**[Launch the DuckyESP Web Flasher](https://cybersecpwnerrr.github.io/DuckyESP/webflasher/)**

Compatible browsers include Chrome, Edge, and Opera with WebSerial support.

### Option 2 — Download files manually

Prebuilt files are available from the [GitHub Releases page](https://github.com/CyberSecPwnerrr/DuckyESP/releases) and in the repository's [`releases/`](./releases) folder.

| File | Purpose |
|---|---|
| [`DuckyESP.apk`](./releases/DuckyESP.apk) | Android companion app (Android 8.0+) |
| [`firmware-esp32s3.bin`](./releases/firmware-esp32s3.bin) | ESP32-S3 firmware |
| [`bootloader.bin`](./releases/bootloader.bin) | Bootloader |
| [`partitions.bin`](./releases/partitions.bin) | Partition table |

## Hardware & Wiring

Use an **ESP32-S3 development board with a native USB-OTG port**, such as an ESP32-S3-DevKitC-1, Waveshare ESP32-S3, or Freenove ESP32-S3.

<div align="center">
  <img src="./assets/wiring-diagram.png" alt="DuckyESP wiring diagram" width="720">
</div>

| Connection | Purpose |
|---|---|
| **Native USB (GPIO 19 / 20)** | Connects to the target PC for USB HID keystrokes. |
| **UART / COM** | Used for flashing and serial output at `115200` baud. |
| **Abort button (optional)** | Momentary switch between `GPIO 4` and `GND`. |

## Quick Setup

### 1. Flash the board

**Using the Web Flasher**

1. Open the [Web Flasher](https://cybersecpwnerrr.github.io/DuckyESP/webflasher/) in Chrome or Edge.
2. Connect the ESP32-S3 to your PC through its UART port.
3. Click **Connect**, select the serial port, and click **Flash**.
4. Open a serial monitor at `115200` baud to view the 6-digit pairing PIN.

**Using Arduino IDE 2.x**

1. Install the **esp32 by Espressif** board package (v3.x).
2. Configure the board:
   - **Board:** `ESP32S3 Dev Module`
   - **USB Mode:** `USB-OTG (TinyUSB)`
   - **USB CDC On Boot:** `Disabled`
   - **Upload Mode:** `UART0 / Hardware CDC`
   - **Partition Scheme:** `Default 4MB with spiffs` (or another scheme with NVS)
3. Open `firmware/DuckyESP/DuckyESP.ino` and upload it.
4. Open the Serial Monitor at `115200` baud to retrieve the 6-digit PIN.

### 2. Install and pair the Android app

1. Download [`DuckyESP.apk`](./releases/DuckyESP.apk) from the repository or the [Releases page](https://github.com/CyberSecPwnerrr/DuckyESP/releases).
2. Install the APK. Alternatively, install it with ADB:

   ```bash
   adb install -r releases/DuckyESP.apk
   ```

3. Open the app and grant Bluetooth permissions.
4. Go to **Device → Scan**, select **DuckyESP**, and enter the PIN shown in the serial monitor.

### 3. Run a script

**USB mode**

1. Select **USB** on the app's Home screen and choose a script under **Scripts**.
2. Connect the ESP32-S3's native USB port to the computer you are authorized to test.
3. Wait for the status to show **USB keyboard ready**, then press **Start**.

**Bluetooth mode**

1. Select **Bluetooth** on the Home screen.
2. Set a keyboard name and tap **Apply name**.
3. Pair with the board from the computer's Bluetooth settings.
4. When it appears under **Connected computers** in the app, tap **Start**. Use **Kick** to disconnect a host.

## DuckyScript Reference

| Command | Example | Description |
|---|---|---|
| `REM` | `REM test script` | Comment; ignored at runtime |
| `STRING` | `STRING hello` | Types text using the active layout |
| `STRINGLN` | `STRINGLN hello` | Types text followed by Enter |
| `DELAY` | `DELAY 500` | Pauses for the specified milliseconds |
| `REPEAT` | `REPEAT 3` | Repeats the previous command `n` times |
| Special keys | `ENTER`, `ESCAPE`, `TAB`, `SPACE`, `BACKSPACE`, `DELETE`, `HOME`, `END`, `PAGEUP`, `PAGEDOWN`, `INSERT`, `CAPSLOCK`, `MENU`, `APP` | Presses a single key |
| Arrow keys | `UP`, `DOWN`, `LEFT`, `RIGHT` | Arrow key input |
| Function keys | `F1`–`F12` | Function key input |
| Modifiers | `CTRL`, `SHIFT`, `ALT`, `GUI` / `WINDOWS` | Key combinations, such as `GUI r` or `CTRL ALT DELETE` |

## Build from Source

### Firmware (PlatformIO)

```bash
cd firmware
python -m platformio run -e esp32-s3
```

### Android app (Gradle)

```bash
./gradlew assembleDebug
```

Debug APK output:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Run unit tests:

```bash
./gradlew testDebugUnitTest
```

## Repository Layout

```text
DuckyESP/
├── .github/workflows/    # Syncs release .bin files into webflasher/firmware/
├── app/                  # Android app (Kotlin / Jetpack Compose)
├── assets/               # Logo, GIF, demo video, and wiring diagram
├── firmware/             # ESP32-S3 firmware (Arduino / TinyUSB / NimBLE)
│   ├── DuckyESP/         # Sketch and source modules
│   └── platformio.ini    # PlatformIO config
├── webflasher/           # WebSerial ESP32-S3 flasher hosted on GitHub Pages
├── docs/                 # BLE GATT protocol spec and docs
├── gradle/               # Gradle wrapper
├── releases/              # Pre-built APK and firmware binaries
└── tools/                 # Keyboard layout generator and helper scripts
```

## Safety & Responsible Use

DuckyESP is intended for **authorized testing, personal automation, and accessibility use** on hardware you own or have permission to test.

Only run scripts on devices and systems where you have permission. Keep the board disconnected or disable it when it is not in use.

## Contributing

Issues and pull requests are welcome.

1. Open an issue describing the bug or feature idea.
2. Fork the repository and create a branch.
3. Build and test your changes.
4. Open a pull request explaining what changed and why.

Plugins and helper tools are also useful ways to contribute—share a folder containing a `plugin.toml` along with a short description.

## Support the Project

DuckyESP is an independent open-source project. If you find it useful, consider giving the repository a ⭐ on GitHub. Stars help other people discover the project and encourage continued development.

Support is optional; the project remains free to use.

## License

See the [LICENSE](LICENSE) file for license terms.

---

<div align="center">

  **DuckyESP** · [GitHub](https://github.com/CyberSecPwnerrr/DuckyESP) · [Releases](https://github.com/CyberSecPwnerrr/DuckyESP/releases) · [Web Flasher](https://cybersecpwnerrr.github.io/DuckyESP/webflasher/)

</div>
