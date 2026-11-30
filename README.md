<p align="center">
  <img src="./assets/DuckyESPlogo.png" alt="DuckyESP Logo" width="220">
</p>

<h1 align="center">DuckyESP</h1>

<p align="center">
  <strong>Turn a cheap ESP32-S3 into a wireless USB & Bluetooth keyboard you control from your phone.</strong>
</p>

<p align="center">
  <a href="https://github.com/CyberSecPwnerrr/DuckyESP/stargazers"><img src="https://img.shields.io/github/stars/CyberSecPwnerrr/DuckyESP?style=flat-square&logo=github" alt="GitHub Stars"></a>
  <a href="https://github.com/CyberSecPwnerrr/DuckyESP/releases"><img src="https://img.shields.io/github/downloads/CyberSecPwnerrr/DuckyESP/total?style=flat-square&logo=github" alt="Total Downloads"></a>
  <a href="https://github.com/CyberSecPwnerrr/DuckyESP/releases/latest"><img src="https://img.shields.io/github/v/release/CyberSecPwnerrr/DuckyESP?style=flat-square" alt="Latest Release"></a>
  <a href="https://github.com/CyberSecPwnerrr/DuckyESP/network/members"><img src="https://img.shields.io/github/forks/CyberSecPwnerrr/DuckyESP?style=flat-square&logo=github" alt="GitHub Forks"></a>
  <a href="https://github.com/CyberSecPwnerrr/DuckyESP/issues"><img src="https://img.shields.io/github/issues/CyberSecPwnerrr/DuckyESP?style=flat-square&logo=github" alt="GitHub Issues"></a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-ESP32--S3-red.svg?style=flat-square" alt="Platform">
  <img src="https://img.shields.io/badge/USB-Native%20HID-blue.svg?style=flat-square" alt="USB Native HID">
  <img src="https://img.shields.io/badge/Bluetooth-BLE%20HID%20Keyboard-orange.svg?style=flat-square" alt="BLE Keyboard">
  <img src="https://img.shields.io/badge/Android-Companion%20App-green.svg?style=flat-square" alt="Android App">
  <img src="https://img.shields.io/badge/Web%20Flasher-Online-purple.svg?style=flat-square" alt="Web Flasher">
</p>

<p align="center">
  <img src="./assets/plugin.gif" alt="DuckyESP Plug-In Animation" width="500">
  <br>
  <em>Yes i know the Gif is vibecoded But atleast it works</em>
</p>

---

## What is this?

**DuckyESP** lets you run DuckyScript keystroke payloads from an **ESP32-S3** using an **Android app** over Bluetooth Low Energy.

Instead of pulling out an SD card every time you want to tweak a script, you just write, edit, and launch your scripts straight from your phone. The ESP32-S3 handles typing on the target machine in two ways:

1. **USB Mode (Native HID):** Plug the ESP32-S3's native USB-OTG port into a PC and it shows up as a regular physical USB keyboard.
2. **Bluetooth Mode (BLE HID):** The ESP32-S3 advertises itself as a wireless Bluetooth keyboard (`0x1812` HID service), so you can pair it with a laptop, desktop, tablet, or phone without plugging anything into the target.

---

## Flash It in Your Browser & Grab the App

### ⚡ Online Web Flasher (Easiest Way)
No need to install Python, PlatformIO, or Arduino IDE. Just open the web flasher in Chrome, Edge, or Opera and flash your ESP32-S3 in a couple of clicks:

👉 **[Launch DuckyESP Web Flasher](https://cybersecpwnerrr.github.io/DuckyESP/webflasher/)**

### 📦 Pre-built Releases
If you'd rather grab the files manually, everything is on the [Releases page](https://github.com/CyberSecPwnerrr/DuckyESP/releases) and in [`releases/`](./releases):

| What | File | Notes |
| :--- | :--- | :--- |
| **Android App** | [`releases/DuckyESP.apk`](./releases/DuckyESP.apk) | Install on Android 8.0+ |
| **Firmware** | [`releases/firmware-esp32s3.bin`](./releases/firmware-esp32s3.bin) | Main ESP32-S3 firmware |
| **Bootloader** | [`releases/bootloader.bin`](./releases/bootloader.bin) | ESP32-S3 bootloader |
| **Partitions** | [`releases/partitions.bin`](./releases/partitions.bin) | Partition table |

---

## What It Can Do

- **Both USB & Bluetooth HID:** Switch between wired USB-OTG injection and wireless BLE keyboard mode right from the app. You can also rename the Bluetooth keyboard on the fly and kick paired hosts whenever you want.
- **PIN-Locked Connection:** Your phone pairs with the ESP32-S3 using a 6-digit PIN (PBKDF2-HMAC-SHA256 + AES-GCM stored in Android Keystore), so random people nearby can't hijack your board.
- **Physical Kill Switch (GPIO 4):** Wire a button to GPIO 4 and GND—if a script goes sideways, press it to immediately stop execution and release all keys.
- **Full Android Companion App:**
  - Script editor with syntax highlighting, undo/redo, search, and error checking before you run anything.
  - Live controls (Start, Pause, Resume, Stop, Abort) with progress tracking.
  - Supports **EN-US** and **DE-DE** keyboard layouts.

---

## Hardware & Wiring

You just need any **ESP32-S3 dev board** with a native USB-OTG port (like an ESP32-S3-DevKitC-1, Waveshare ESP32-S3, or Freenove ESP32-S3).

<p align="center">
  <img src="./assets/wiring-diagram.png" alt="DuckyESP Wiring Diagram" width="750">
</p>

- **Native USB Port (GPIO 19/20):** Plugs into the target computer for USB keyboard output.
- **UART / COM Port:** Plugs into your own PC for flashing the firmware and reading serial logs (`115200` baud).
- **Abort Button (Optional, but nice to have):** Connect a simple push button between **GPIO 4** and **GND**.

---

## Getting Started

### 1. Flash the ESP32-S3

#### Option A: Online Web Flasher (Recommended)
1. Open **[https://cybersecpwnerrr.github.io/DuckyESP/webflasher/](https://cybersecpwnerrr.github.io/DuckyESP/webflasher/)** in Chrome or Edge.
2. Plug your ESP32-S3 into your PC using the **UART** port.
3. Hit **Connect**, pick your board's COM port, and click **Flash**.
4. Open the serial monitor (`115200` baud) to see your 6-digit pairing PIN.

#### Option B: Arduino IDE 2.x
1. Install the **esp32 by Espressif** board package (v3.x).
2. Set your board options:
   - **Board:** `ESP32S3 Dev Module`
   - **USB Mode:** `USB-OTG (TinyUSB)`
   - **USB CDC On Boot:** `Disabled`
   - **Upload Mode:** `UART0 / Hardware CDC`
   - **Partition Scheme:** `Default 4MB with spiffs` (or anything with NVS)
3. Open `firmware/DuckyESP/DuckyESP.ino` and upload.
4. Open the Serial Monitor at `115200` baud to grab your 6-digit pairing PIN.

---

### 2. Install the Android App

1. Download [`DuckyESP.apk`](./releases/DuckyESP.apk) from [Releases](https://github.com/CyberSecPwnerrr/DuckyESP/releases) and install it on your phone (or use ADB):
   ```bash
   adb install -r releases/DuckyESP.apk
   ```
2. Open **DuckyESP** and allow Bluetooth permissions.
3. Go to **Device** -> **Scan**, tap **DuckyESP**, and type in the 6-digit PIN from the serial monitor.

---

### 3. Run a Script

#### USB Mode
1. On the Home screen, pick **USB** under Output.
2. Pick a script from the **Scripts** tab.
3. Plug the ESP32-S3's native USB port into the target PC.
4. Once it says **"USB keyboard ready"** (green), hit **Start**.

#### Bluetooth Mode
1. On the Home screen, pick **Bluetooth** under Output.
2. Give your keyboard a name (like `DuckyESP Keyboard`) and hit **Apply name**.
3. Pair with it from the target PC's Bluetooth settings.
4. Once the target shows up under **Connected computers** in the app, hit **Start**.
5. Tap **Kick** anytime to disconnect and forget a paired host.

---

## Supported DuckyScript Commands

| Command | Example | What it does |
| :--- | :--- | :--- |
| `REM` | `REM hello world` | Comment (skipped when running) |
| `STRING` | `STRING echo hi` | Types out text using the selected keyboard layout |
| `STRINGLN` | `STRINGLN echo hi` | Types out text and presses Enter |
| `DELAY` | `DELAY 500` | Waits for `N` milliseconds |
| `REPEAT` | `REPEAT 5` | Repeats the previous line `N` times |
| Special Keys | `ENTER`, `ESCAPE`, `TAB`, `SPACE`, `BACKSPACE`, `DELETE`, `HOME`, `END`, `PAGEUP`, `PAGEDOWN`, `INSERT`, `CAPSLOCK`, `MENU`, `APP` | Presses a single key |
| Arrow Keys | `UP`, `DOWN`, `LEFT`, `RIGHT` | Arrow navigation |
| Function Keys | `F1` - `F12` | Function keys |
| Modifiers | `CTRL`, `SHIFT`, `ALT`, `GUI` / `WINDOWS` | Key combos (e.g. `GUI r`, `CTRL ALT DELETE`) |

---

## Building from Source

### Firmware (PlatformIO)
```bash
cd firmware
python -m platformio run -e esp32-s3
```

### Android App (Gradle)
```bash
./gradlew assembleDebug
```
The APK will be at `app/build/outputs/apk/debug/app-debug.apk`.

Run unit tests:
```bash
./gradlew testDebugUnitTest
```

---

## What's in the Repo

```
DuckyESP/
├── .github/workflows/    # GitHub Actions (auto-syncs release binaries to webflasher)
├── app/                  # Android app source (Kotlin + Jetpack Compose)
├── assets/               # Logo, GIF, and wiring diagram
├── firmware/             # ESP32-S3 firmware (C++ / Arduino / TinyUSB / NimBLE)
│   ├── DuckyESP/         # Main sketch and modules
│   └── platformio.ini    # PlatformIO config
├── webflasher/           # Browser-based ESP32-S3 WebSerial flasher (GitHub Pages)
├── docs/                 # Technical docs & BLE GATT protocol spec
├── gradle/               # Gradle wrapper
├── releases/             # Pre-built APK and firmware binaries
├── tools/                # Helper scripts & keyboard layout generators
└── README.md             # You are here
```

---

## Disclaimer

This project is meant for authorized security testing, accessibility, and automating tasks on devices you own or have permission to test. Don't be weird with it—always unplug or disable it when you're done.
