#include <Arduino.h>

#include "BleKeyboardSink.h"
#include "BleManager.h"
#include "ButtonMonitor.h"
#include "CommandProtocol.h"
#include "Config.h"
#include "ConfigManager.h"
#include "Crypto.h"
#include "DeviceConfig.h"
#include "DeviceStateManager.h"
#include "EspPlatform.h"
#include "HidKeyboardManager.h"
#include "OutputRouter.h"

static HidKeyboardManager hid;
static BleKeyboardSink bleSink;
static duckyesp::OutputRouter router(hid, bleSink);
static EspPlatform platform(hid, router);
static ConfigManager configManager;
static duckyesp::DeviceStateManager device(router, configManager, platform);
static duckyesp::CommandProtocol protocol(device);
static BleManager ble(device, protocol);
static ButtonMonitor button(device);

static char pendingPin[duckyesp::kPinDigits + 1] = {0};
static uint32_t lastPinPrint = 0;

static void provisionPin() {
    duckyesp::generatePin(platform, pendingPin);
    duckyesp::Credentials credentials;
    duckyesp::createCredentials(platform, pendingPin, credentials);
    device.credentials() = credentials;
    if (!device.saveCredentials()) {
        Serial.println("ERROR: could not store pairing credentials");
    }
    duckyesp::secureZero(&credentials, sizeof(credentials));
}

static void printPin() {
    Serial.printf("DuckyESP pairing PIN: %s\n", pendingPin);
    Serial.println("Enter this PIN in the DuckyESP app. It is shown only until the first successful pairing.");
}

void setup() {
    Serial.begin(115200);
    delay(200);
    Serial.printf("DuckyESP firmware %u.%u.%u protocol %u\n", duckyesp::kFirmwareMajor, duckyesp::kFirmwareMinor,
                  duckyesp::kFirmwarePatch, duckyesp::kProtocolVersion);

    if (!configManager.begin()) {
        Serial.println("ERROR: persistent storage unavailable, using defaults");
    }
    device.init();
    router.setMode(device.config().outputMode);
    platform.attachConfig(&device.config());
    hid.begin();

    bool resetRequested = button.heldAtBoot(duckyesp::kFactoryResetHoldMs);
    if (!device.credentials().valid || resetRequested) {
        provisionPin();
        printPin();
        lastPinPrint = millis();
    } else {
        Serial.println("Paired credentials loaded. Hold the abort button for 3 seconds while resetting to generate a new PIN.");
    }

    platform.attachBle(&ble);
    bleSink.attach(&ble);
    ble.begin();
    button.begin();
    Serial.printf("BLE advertising as %s (%s mode)\n",
                  device.config().outputMode == duckyesp::kOutputModeBle ? device.config().bleName : device.config().name,
                  device.config().outputMode == duckyesp::kOutputModeBle ? "BLE keyboard" : "USB");
}

void loop() {
    uint32_t now = millis();
    ble.poll(now);
    protocol.tick(now, ble);
    if (button.consumePress()) {
        ble.requestAdvertising(now);
    }
    if (pendingPin[0] != 0) {
        if (device.authenticated()) {
            duckyesp::secureZero(pendingPin, sizeof(pendingPin));
        } else if (now - lastPinPrint >= 5000) {
            printPin();
            lastPinPrint = now;
        }
    }
    delay(1);
}
