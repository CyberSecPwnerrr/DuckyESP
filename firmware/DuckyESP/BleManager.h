#pragma once

#include <stddef.h>
#include <stdint.h>

#include <atomic>

#include <freertos/FreeRTOS.h>
#include <freertos/queue.h>
#include <freertos/semphr.h>

#include <BLEDevice.h>
#include <BLEHIDDevice.h>
#include <BLEServer.h>
#include <BLEUtils.h>
#include <host/ble_hs.h>

#include "CommandProtocol.h"
#include "Config.h"
#include "DeviceStateManager.h"
#include "Platform.h"

class BleManager : public BLEServerCallbacks, public BLECharacteristicCallbacks, public duckyesp::Responder {
public:
    BleManager(duckyesp::DeviceStateManager& device, duckyesp::CommandProtocol& protocol);

    void begin();
    void poll(uint32_t now);
    void requestAdvertising(uint32_t now);
    void applyConfig();

    bool send(const uint8_t* frame, size_t len) override;
    bool sendHidReport(const uint8_t report[8]);

    size_t listHosts(duckyesp::HostInfo* out, size_t capacity);
    bool kickHost(const uint8_t address[6]);
    size_t kickAllHosts();
    bool hostConnected();

    using BLEServerCallbacks::onConnect;
    using BLEServerCallbacks::onDisconnect;
    using BLECharacteristicCallbacks::onWrite;

    void onConnect(BLEServer* server, ble_gap_conn_desc* desc) override;
    void onDisconnect(BLEServer* server, ble_gap_conn_desc* desc) override;
    void onWrite(BLECharacteristic* characteristic, ble_gap_conn_desc* desc) override;

private:
    struct RxItem {
        uint16_t len;
        uint8_t data[duckyesp::kMaxFrameBytes];
    };

    struct Link {
        bool used;
        bool reject;
        bool closing;
        uint16_t connId;
        uint8_t address[6];
        ble_addr_t peer;
        uint32_t sinceMs;
    };

    struct Block {
        bool used;
        uint8_t address[6];
        uint32_t untilMs;
    };

    static constexpr size_t kLinkSlots = duckyesp::kMaxLinks + 2;
    static constexpr size_t kBlockSlots = 4;

    void startAdvertising();
    void stopAdvertising();
    const char* advertisedName() const;
    size_t linkLimit() const;
    size_t activeLinks();
    size_t connectableLinkCount();
    bool isBlocked(const uint8_t address[6], uint32_t now);
    void addBlock(const uint8_t address[6], uint32_t now);
    void closeLink(uint16_t connId, const ble_addr_t& peer, bool forgetBond);
    Link* findLink(uint16_t connId);

    duckyesp::DeviceStateManager& device_;
    duckyesp::CommandProtocol& protocol_;
    BLEServer* server_;
    BLECharacteristic* rx_;
    BLECharacteristic* tx_;
    BLEHIDDevice* hid_;
    BLECharacteristic* input_;
    QueueHandle_t queue_;
    SemaphoreHandle_t mutex_;
    Link links_[kLinkSlots];
    Block blocks_[kBlockSlots];
    int32_t controller_;
    std::atomic<bool> controllerEvent_;
    std::atomic<bool> controllerLost_;
    std::atomic<bool> linkChanged_;
    bool advertising_;
    uint32_t advertiseUntil_;
    bool windowOpen_;
};
