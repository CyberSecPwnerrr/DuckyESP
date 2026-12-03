#pragma once

#include <stddef.h>
#include <stdint.h>

namespace duckyesp {

constexpr uint8_t kFirmwareMajor = 1;
constexpr uint8_t kFirmwareMinor = 1;
constexpr uint8_t kFirmwarePatch = 0;
constexpr uint8_t kProtocolVersion = 1;

constexpr int kAbortButtonGpio = 4;
constexpr bool kAbortButtonActiveLow = true;
constexpr uint32_t kButtonSamplePeriodMs = 2;
constexpr uint8_t kButtonStableSamples = 6;
constexpr uint32_t kFactoryResetHoldMs = 3000;

constexpr size_t kMaxScriptBytes = 32768;
constexpr size_t kMaxLineBytes = 512;
constexpr size_t kMaxLines = 4000;
constexpr size_t kMaxFrameBytes = 240;
constexpr size_t kMaxChunkBytes = 200;
constexpr size_t kMaxReportedIssues = 8;
constexpr size_t kMaxNameLength = 20;
constexpr size_t kCommandPreviewBytes = 24;

constexpr uint32_t kMinDelayMs = 1;
constexpr uint32_t kMaxDelayMs = 600000;
constexpr uint32_t kMaxDefaultDelayMs = 10000;
constexpr uint32_t kMaxRepeat = 1000;
constexpr size_t kMaxVariables = 16;
constexpr size_t kMaxVariableName = 16;
constexpr size_t kMaxBlockDepth = 8;
constexpr size_t kMaxExpressionDepth = 6;
constexpr size_t kMaxControlStepsPerTick = 32;
constexpr uint16_t kMaxTypingDelayMs = 1000;
constexpr uint16_t kMaxStartDelayMs = 30000;
constexpr uint16_t kDefaultTypingDelayMs = 10;
constexpr uint16_t kDefaultStartDelayMs = 1000;

constexpr uint32_t kPinIterations = 10000;
constexpr size_t kNonceBytes = 16;
constexpr size_t kSaltBytes = 16;
constexpr size_t kKeyBytes = 32;
constexpr size_t kPinDigits = 6;
constexpr uint8_t kMaxAuthFailures = 5;
constexpr uint32_t kLockoutMs = 30000;

constexpr uint32_t kStatusPushIntervalMs = 250;
constexpr uint32_t kReconnectAdvertiseWindowMs = 120000;

constexpr uint8_t kOutputModeUsb = 0;
constexpr uint8_t kOutputModeBle = 1;
constexpr size_t kAddressBytes = 6;
constexpr size_t kMaxLinks = 2;
constexpr size_t kMaxHostsReported = 4;
constexpr uint32_t kHostBlockMs = 120000;
constexpr uint16_t kBleKeyboardAppearance = 0x03C1;

constexpr const char* kDefaultDeviceName = "DuckyESP";
constexpr const char* kDefaultBleName = "DuckyESP Keyboard";
constexpr const char* kServiceUuid = "d5c70001-6b3e-4c0a-9a53-4d7e5e2f0001";
constexpr const char* kRxCharacteristicUuid = "d5c70002-6b3e-4c0a-9a53-4d7e5e2f0001";
constexpr const char* kTxCharacteristicUuid = "d5c70003-6b3e-4c0a-9a53-4d7e5e2f0001";

}
