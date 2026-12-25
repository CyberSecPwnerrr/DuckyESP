<div align="center">
  <img src="./assets/DuckyESPlogo.png" alt="DuckyESP Logo" width="200">
  <h1>DuckyESP</h1>
  <p>Wireless USB &amp; Bluetooth HID keyboard script runner for ESP32-S3, controlled from Android.</p>

  <p>
    <a href="https://github.com/CyberSecPwnerrr/DuckyESP/stargazers"><img src="https://img.shields.io/github/stars/CyberSecPwnerrr/DuckyESP?style=for-the-badge&logo=github&color=1f2328" alt="GitHub Stars"></a>
    <a href="https://github.com/CyberSecPwnerrr/DuckyESP/releases"><img src="https://img.shields.io/github/downloads/CyberSecPwnerrr/DuckyESP/total?style=for-the-badge&logo=github&color=1f2328" alt="Total Downloads"></a>
    <a href="https://img.shields.io/badge/Clones-171-blue?style=for-the-badge"><img src="https://img.shields.io/badge/Clones-171-blue?style=for-the-badge" alt="Clones"></a>
    <a href="https://img.shields.io/badge/Unique_Cloners-84-green?style=for-the-badge"><img src="https://img.shields.io/badge/Unique_Cloners-84-green?style=for-the-badge" alt="Unique Cloners"></a>
    <a href="https://img.shields.io/badge/Views-150-orange?style=for-the-badge"><img src="https://img.shields.io/badge/Views-150-orange?style=for-the-badge" alt="Views"></a>
    <a href="https://img.shields.io/badge/Unique_Visitors-6-purple?style=for-the-badge"><img src="https://img.shields.io/badge/Unique_Visitors-6-purple?style=for-the-badge" alt="Unique Visitors"></a>
    <a href="https://github.com/CyberSecPwnerrr/DuckyESP/releases/latest"><img src="https://img.shields.io/github/v/release/CyberSecPwnerrr/DuckyESP?style=for-the-badge&color=2ea44f" alt="Latest Release"></a>
    <a href="https://github.com/CyberSecPwnerrr/DuckyESP/network/members"><img src="https://img.shields.io/github/forks/CyberSecPwnerrr/DuckyESP?style=for-the-badge&logo=github&color=1f2328" alt="GitHub Forks"></a>
    <a href="https://github.com/CyberSecPwnerrr/DuckyESP/issues"><img src="https://img.shields.io/github/issues/CyberSecPwnerrr/DuckyESP?style=for-the-badge&logo=github&color=1f2328" alt="GitHub Issues"></a>
  </p>

  <p>
    <img src="https://img.shields.io/badge/ESP32--S3-Firmware-E7352C?style=flat-square" alt="ESP32-S3">
    <img src="https://img.shields.io/badge/USB-Native%20HID-0969DA?style=flat-square" alt="USB Native HID">
    <img src="https://img.shields.io/badge/Bluetooth-BLE%20HID-0082FC?style=flat-square" alt="BLE HID">
    <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=flat-square" alt="Android">
    <img src="https://img.shields.io/badge/Web%20Flasher-WebSerial-8957E5?style=flat-square" alt="Web Flasher">
  </p>

  <br>

  <img src="./assets/plugin.gif" alt="DuckyESP Plug-In Animation" width="480">
  <br>
  <sub>Yes i know the Gif is vibecoded But atleast it works</sub>
</div>

<br>

## Demo

<div align="center">
  <img src="./assets/Demo.gif" alt="DuckyESP Demo" width="720">
  <br>
  <sub>Full 1080p video: <a href="./assets/Demo.mp4">assets/Demo.mp4</a> | <a href="https://cybersecpwnerrr.github.io/DuckyESP/webflasher/#demo">Watch on Website</a></sub>
</div>

---

## IMPORTANT NOTICE
Added Remote To The WebFlasher To Control The DuckyESP BUT I couldnt get it working so Soon i hope ill manage to fix it!
DuckyESP Only Works For PCs As For Now i Dont Know How To Implement it So it Works On Phones Aswell. Sorry Guys!
I Hope You Still Love This Project So Stay Tuned!

## About

DuckyESP turns an ESP32-S3 board into a programmable USB and Bluetooth keyboard that you manage from your Android phone.

Normally with a USB Rubber Ducky, you have to pull out the microSD card, edit a file on your PC, put it back in, and plug it back into the target. With this, your phone connects to the ESP32-S3 over BLE so you can write, check, store, and trigger DuckyScript payloads straight from the app.

The board supports two output modes:

- **USB Mode** - Plug the native USB-OTG port into a computer and it acts like a normal physical USB keyboard.
- **Bluetooth Mode** - The ESP32-S3 advertises itself as a standard BLE HID keyboard (`0x1812`), so you can pair it wirelessly with any PC, Mac, tablet, or phone.

---

## Install & Flash

### Option 1: Web Flasher (No Setup Needed)

If you have Chrome, Edge, or Opera, you can flash the ESP32-S3 straight from your browser without installing Arduino IDE or PlatformIO:

**[Open DuckyESP Web Flasher](https://cybersecpwnerrr.github.io/DuckyESP/webflasher/)**

### Option 2: Manual Downloads

All compiled binaries are on the [Releases page](https://github.com/CyberSecPwnerrr/DuckyESP/releases) and inside [`releases/`](./releases):

| File | What it is |
| :--- | :--- |
| [`releases/DuckyESP.apk`](./releases/DuckyESP.apk) | Android app (Android 8.0+) |
| [`releases/firmware-esp32s3.bin`](./releases/firmware-esp32s3.bin) | ESP32-S3 firmware binary |
| [`releases/bootloader.bin`](./releases/bootloader.bin) | Bootloader binary |
| [`releases/partitions.bin`](./releases/partitions.bin) | Partition table binary |

---

## Features

- **USB + Bluetooth HID** - Switch between wired USB-OTG and wireless BLE keyboard mode from the app. You can also change the advertised Bluetooth device name and kick paired hosts at any time.
- **PIN-Protected Pairing** - The app pairs with the ESP32-S3 using a 6-digit PIN (PBKDF2-HMAC-SHA256 + AES-GCM via Android Keystore) so nobody else nearby can connect and run scripts on your board.
- **Hardware Kill Switch** - Wire a push button between `GPIO 4` and `GND` to immediately halt any running script and release all pressed keys.
- **Android Companion App** - Built-in script editor with syntax highlighting, undo/redo, search, syntax validation, live Start/Pause/Resume/Stop/Abort controls, and EN-US / DE-DE keyboard layout support.

---

## Hardware & Wiring

Any **ESP32-S3** dev board with a native USB-OTG port works (ESP32-S3-DevKitC-1, Waveshare ESP32-S3, Freenove ESP32-S3, etc.).

<div align="center">
  <img src="./assets/wiring-diagram.png" alt="DuckyESP Wiring Diagram" width="720">
</div>

- **Native USB (GPIO 19 / 20)** - Goes to the target PC for USB HID keystrokes.
- **UART / COM** - Connects to your PC for flashing and reading serial output (`115200` baud).
- **Abort Button (optional)** - Momentary switch between `GPIO 4` and `GND`.

---

## Quick Setup

### 1. Flash the Board

**Using the Web Flasher:**
1. Open [the Web Flasher](https://cybersecpwnerrr.github.io/DuckyESP/webflasher/) in Chrome or Edge.
2. Plug the ESP32-S3 into your PC via the **UART** port.
3. Click **Connect**, pick the serial port, and click **Flash**.
4. Open the serial monitor at `115200` baud to see the 6-digit pairing PIN.

**Using Arduino IDE 2.x:**
1. Install the **esp32 by Espressif** board package (v3.x).
2. Set the board options:
   - **Board:** `ESP32S3 Dev Module`
   - **USB Mode:** `USB-OTG (TinyUSB)`
   - **USB CDC On Boot:** `Disabled`
   - **Upload Mode:** `UART0 / Hardware CDC`
   - **Partition Scheme:** `Default 4MB with spiffs` (or any scheme with NVS)
3. Open `firmware/DuckyESP/DuckyESP.ino` and upload.
4. Open the Serial Monitor at `115200` baud to get your 6-digit PIN.

### 2. Install the App

1. Grab [`DuckyESP.apk`](./releases/DuckyESP.apk) from [Releases](https://github.com/CyberSecPwnerrr/DuckyESP/releases) and install it on your phone, or push it over ADB:
   ```bash
   adb install -r releases/DuckyESP.apk
   ```
2. Open the app and grant Bluetooth permissions.
3. Go to **Device** -> **Scan**, pick **DuckyESP**, and enter the 6-digit PIN from the serial monitor.

### 3. Run a Payload

**USB Mode:**
1. Select **USB** on the Home screen and pick a script in **Scripts**.
2. Plug the ESP32-S3's native USB port into the target PC.
3. Wait for the status to turn green ("USB keyboard ready") and press **Start**.

**Bluetooth Mode:**
1. Select **Bluetooth** on the Home screen.
2. Set a keyboard name (e.g. `DuckyESP Keyboard`) and tap **Apply name**.
3. Pair with it from the target device's Bluetooth settings.
4. Once it shows up under **Connected computers** in the app, tap **Start**. Use **Kick** to drop and unpair a host whenever you want.

---

## DuckyScript Reference

| Command | Example | Description |
| :--- | :--- | :--- |
| `REM` | `REM test script` | Comment, ignored at runtime |
| `STRING` | `STRING hello` | Types text using the active layout |
| `STRINGLN` | `STRINGLN hello` | Types text followed by Enter |
| `DELAY` | `DELAY 500` | Pauses for the given milliseconds |
| `REPEAT` | `REPEAT 3` | Repeats the previous command `n` times |
| Special Keys | `ENTER`, `ESCAPE`, `TAB`, `SPACE`, `BACKSPACE`, `DELETE`, `HOME`, `END`, `PAGEUP`, `PAGEDOWN`, `INSERT`, `CAPSLOCK`, `MENU`, `APP` | Single key press |
| Arrow Keys | `UP`, `DOWN`, `LEFT`, `RIGHT` | Arrow keys |
| Function Keys | `F1` - `F12` | Function keys |
| Modifiers | `CTRL`, `SHIFT`, `ALT`, `GUI` / `WINDOWS` | Key combinations (e.g. `GUI r`, `CTRL ALT DELETE`) |

---

## Building from Source

**Firmware (PlatformIO):**
```bash
cd firmware
python -m platformio run -e esp32-s3
```

**Android App (Gradle):**
```bash
./gradlew assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`

Unit tests:
```bash
./gradlew testDebugUnitTest
```

---

## Repo Layout

```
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
├── releases/             # Pre-built APK and firmware binaries
└── tools/                # Keyboard layout generator and helper scripts
```

---

## Disclaimer

For authorized testing, personal automation, and accessibility use on hardware you own or have permission to test. Unplug or disable it when you're not using it.

If you find DuckyESP useful, consider giving the repository a ⭐ on GitHub. Stars help others discover the project and support continued development.
