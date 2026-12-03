#include "BleManager.h"

#include <Arduino.h>
#include <string.h>

#include "Config.h"
#include "Protocol.h"

namespace {

const uint8_t kReportMap[] = {
    0x05, 0x01, 0x09, 0x06, 0xA1, 0x01, 0x85, 0x01,
    0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
    0x95, 0x01, 0x75, 0x08, 0x81, 0x01,
    0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65, 0x05, 0x07, 0x19, 0x00, 0x29, 0x65, 0x81, 0x00,
    0xC0};

constexpr uint8_t kHidReportId = 1;
constexpr uint32_t kHidReportGapMs = 6;

void toDisplayOrder(const uint8_t native[6], uint8_t display[6]) {
    for (int i = 0; i < 6; i++) {
        display[i] = native[5 - i];
    }
}

}

BleManager::BleManager(duckyesp::DeviceStateManager& device, duckyesp::CommandProtocol& protocol)
    : device_(device),
      protocol_(protocol),
      server_(nullptr),
      rx_(nullptr),
      tx_(nullptr),
      hid_(nullptr),
      input_(nullptr),
      queue_(nullptr),
      mutex_(nullptr),
      controller_(-1),
      controllerEvent_(false),
      controllerLost_(false),
      linkChanged_(false),
      advertising_(false),
      advertiseUntil_(0),
      windowOpen_(true) {
    memset(links_, 0, sizeof(links_));
    memset(blocks_, 0, sizeof(blocks_));
}

const char* BleManager::advertisedName() const {
    const duckyesp::DeviceConfig& c = device_.config();
    return c.outputMode == duckyesp::kOutputModeBle ? c.bleName : c.name;
}

size_t BleManager::linkLimit() const {
    return device_.config().outputMode == duckyesp::kOutputModeBle ? duckyesp::kMaxLinks : 1;
}

size_t BleManager::activeLinks() {
    size_t n = 0;
    xSemaphoreTake(mutex_, portMAX_DELAY);
    for (size_t i = 0; i < kLinkSlots; i++) {
        if (links_[i].used && !links_[i].reject) {
            n++;
        }
    }
    xSemaphoreGive(mutex_);
    return n;
}

void BleManager::begin() {
    queue_ = xQueueCreate(8, sizeof(RxItem));
    mutex_ = xSemaphoreCreateMutex();
    BLEDevice::init(advertisedName());
    BLEDevice::setMTU(247);

    ble_hs_cfg.sm_io_cap = BLE_HS_IO_NO_INPUT_OUTPUT;
    ble_hs_cfg.sm_bonding = 1;
    ble_hs_cfg.sm_mitm = 0;
    ble_hs_cfg.sm_sc = 1;
    ble_hs_cfg.sm_our_key_dist = BLE_SM_PAIR_KEY_DIST_ENC | BLE_SM_PAIR_KEY_DIST_ID;
    ble_hs_cfg.sm_their_key_dist = BLE_SM_PAIR_KEY_DIST_ENC | BLE_SM_PAIR_KEY_DIST_ID;

    server_ = BLEDevice::createServer();
    server_->setCallbacks(this);

    BLEService* service = server_->createService(duckyesp::kServiceUuid);
    rx_ = service->createCharacteristic(duckyesp::kRxCharacteristicUuid,
                                        BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_WRITE_NR);
    rx_->setCallbacks(this);
    tx_ = service->createCharacteristic(duckyesp::kTxCharacteristicUuid, BLECharacteristic::PROPERTY_NOTIFY);
    service->start();

    hid_ = new BLEHIDDevice(server_);
    input_ = hid_->inputReport(kHidReportId);
    hid_->manufacturer()->setValue("DuckyESP");
    hid_->pnp(0x02, 0xE502, 0xA111, 0x0210);
    hid_->hidInfo(0x00, 0x01);
    hid_->reportMap(const_cast<uint8_t*>(kReportMap), sizeof(kReportMap));
    hid_->startServices();
    hid_->setBatteryLevel(100);

    advertiseUntil_ = millis() + duckyesp::kReconnectAdvertiseWindowMs;
    windowOpen_ = true;
    startAdvertising();
}

void BleManager::startAdvertising() {
    BLEAdvertising* adv = BLEDevice::getAdvertising();
    BLEAdvertisementData advData;
    advData.setFlags(ESP_BLE_ADV_FLAG_GEN_DISC | ESP_BLE_ADV_FLAG_BREDR_NOT_SPT);
    if (device_.config().outputMode == duckyesp::kOutputModeBle) {
        advData.setAppearance(duckyesp::kBleKeyboardAppearance);
    }
    advData.setCompleteServices(BLEUUID(duckyesp::kServiceUuid));
    BLEAdvertisementData scanData;
    scanData.setName(advertisedName());
    adv->setAdvertisementData(advData);
    adv->setScanResponseData(scanData);
    BLEDevice::startAdvertising();
    advertising_ = true;
}

void BleManager::stopAdvertising() {
    BLEDevice::stopAdvertising();
    advertising_ = false;
}

void BleManager::requestAdvertising(uint32_t now) {
    advertiseUntil_ = now + duckyesp::kReconnectAdvertiseWindowMs;
    windowOpen_ = true;
}

void BleManager::applyConfig() {
    ble_svc_gap_device_name_set(advertisedName());
    if (advertising_) {
        stopAdvertising();
        startAdvertising();
    }
}

BleManager::Link* BleManager::findLink(uint16_t connId) {
    for (size_t i = 0; i < kLinkSlots; i++) {
        if (links_[i].used && links_[i].connId == connId) {
            return &links_[i];
        }
    }
    return nullptr;
}

bool BleManager::isBlocked(const uint8_t address[6], uint32_t now) {
    for (size_t i = 0; i < kBlockSlots; i++) {
        if (!blocks_[i].used) {
            continue;
        }
        if (static_cast<int32_t>(blocks_[i].untilMs - now) <= 0) {
            blocks_[i].used = false;
            continue;
        }
        if (memcmp(blocks_[i].address, address, 6) == 0) {
            return true;
        }
    }
    return false;
}

void BleManager::addBlock(const uint8_t address[6], uint32_t now) {
    size_t slot = 0;
    bool found = false;
    for (size_t i = 0; i < kBlockSlots; i++) {
        if (blocks_[i].used && memcmp(blocks_[i].address, address, 6) == 0) {
            slot = i;
            found = true;
            break;
        }
        if (!blocks_[i].used && !found) {
            slot = i;
            found = true;
        }
    }
    if (!found) {
        slot = 0;
        uint32_t oldest = blocks_[0].untilMs;
        for (size_t i = 1; i < kBlockSlots; i++) {
            if (static_cast<int32_t>(blocks_[i].untilMs - oldest) < 0) {
                oldest = blocks_[i].untilMs;
                slot = i;
            }
        }
    }
    blocks_[slot].used = true;
    memcpy(blocks_[slot].address, address, 6);
    blocks_[slot].untilMs = now + duckyesp::kHostBlockMs;
}

void BleManager::closeLink(uint16_t connId, const ble_addr_t& peer, bool forgetBond) {
    server_->disconnect(connId);
    if (forgetBond) {
        ble_store_util_delete_peer(&peer);
    }
}

bool BleManager::send(const uint8_t* frame, size_t len) {
    if (tx_ == nullptr || len == 0 || len > duckyesp::kMaxFrameBytes) {
        return false;
    }
    xSemaphoreTake(mutex_, portMAX_DELAY);
    int32_t target = controller_;
    xSemaphoreGive(mutex_);
    if (target < 0) {
        return false;
    }
    tx_->setValue(frame, len);
    tx_->notify();
    return true;
}

bool BleManager::sendHidReport(const uint8_t report[8]) {
    if (input_ == nullptr) {
        return false;
    }
    if (connectableLinkCount() == 0) {
        return false;
    }
    input_->setValue(report, 8);
    input_->notify();
    vTaskDelay(pdMS_TO_TICKS(kHidReportGapMs));
    return true;
}

size_t BleManager::listHosts(duckyesp::HostInfo* out, size_t capacity) {
    uint32_t now = millis();
    size_t n = 0;
    xSemaphoreTake(mutex_, portMAX_DELAY);
    for (size_t i = 0; i < kLinkSlots && n < capacity; i++) {
        const Link& l = links_[i];
        if (l.used && !l.reject && !l.closing && static_cast<int32_t>(l.connId) != controller_) {
            memcpy(out[n].address, l.address, 6);
            out[n].connectedMs = now - l.sinceMs;
            n++;
        }
    }
    xSemaphoreGive(mutex_);
    return n;
}

size_t BleManager::connectableLinkCount() {
    // A link can receive HID reports whether or not it is also the app's control
    // connection: on Android (and most OSes), the app's custom control connection and
    // the OS's own Bluetooth-HID link to the same phone are the same underlying BLE
    // connection, so a phone that both runs the app and receives keystrokes is the
    // normal case, not an exception. notify() only reaches peers that have actually
    // subscribed to this characteristic, so treating this link as usable here is
    // harmless even before any subscription happens.
    size_t count = 0;
    xSemaphoreTake(mutex_, portMAX_DELAY);
    for (size_t i = 0; i < kLinkSlots; i++) {
        if (links_[i].used && !links_[i].reject && !links_[i].closing) {
            count++;
        }
    }
    xSemaphoreGive(mutex_);
    return count;
}

bool BleManager::hostConnected() {
    // Used only to decide whether BLE output can keep running (see EspPlatform::usbReady()
    // and DeviceStateManager::tick()): any usable link counts, including the controller's
    // own. This is deliberately NOT listHosts() > 0, which excludes the controller because
    // it is reported to the app as "other paired hosts" and must stay that way for that UI.
    return connectableLinkCount() > 0;
}

bool BleManager::kickHost(const uint8_t address[6]) {
    uint32_t now = millis();
    uint16_t connId = 0;
    ble_addr_t peer;
    uint8_t addr[6];
    bool found = false;
    xSemaphoreTake(mutex_, portMAX_DELAY);
    for (size_t i = 0; i < kLinkSlots; i++) {
        Link& l = links_[i];
        if (l.used && !l.closing && static_cast<int32_t>(l.connId) != controller_ && memcmp(l.address, address, 6) == 0) {
            l.closing = true;
            connId = l.connId;
            peer = l.peer;
            memcpy(addr, l.address, 6);
            addBlock(addr, now);
            found = true;
            break;
        }
    }
    xSemaphoreGive(mutex_);
    if (!found) {
        return false;
    }
    closeLink(connId, peer, true);
    requestAdvertising(now);
    return true;
}

size_t BleManager::kickAllHosts() {
    duckyesp::HostInfo hosts[duckyesp::kMaxHostsReported];
    size_t count = listHosts(hosts, duckyesp::kMaxHostsReported);
    size_t kicked = 0;
    for (size_t i = 0; i < count; i++) {
        if (kickHost(hosts[i].address)) {
            kicked++;
        }
    }
    return kicked;
}

void BleManager::onConnect(BLEServer* server, ble_gap_conn_desc* desc) {
    uint32_t now = millis();
    uint16_t connId = desc->conn_handle;
    bool placed = false;
    xSemaphoreTake(mutex_, portMAX_DELAY);
    for (size_t i = 0; i < kLinkSlots; i++) {
        if (!links_[i].used) {
            links_[i].used = true;
            links_[i].closing = false;
            links_[i].connId = connId;
            links_[i].sinceMs = now;
            links_[i].peer = desc->peer_id_addr;
            toDisplayOrder(desc->peer_id_addr.val, links_[i].address);
            size_t active = 0;
            for (size_t j = 0; j < kLinkSlots; j++) {
                if (links_[j].used && !links_[j].reject) {
                    active++;
                }
            }
            links_[i].reject = active > linkLimit() || isBlocked(links_[i].address, now);
            placed = true;
            break;
        }
    }
    xSemaphoreGive(mutex_);
    if (!placed) {
        server->disconnect(connId);
    }
    linkChanged_.store(true);
}

void BleManager::onDisconnect(BLEServer* server, ble_gap_conn_desc* desc) {
    (void)server;
    uint16_t connId = desc->conn_handle;
    xSemaphoreTake(mutex_, portMAX_DELAY);
    Link* l = findLink(connId);
    if (l != nullptr) {
        memset(l, 0, sizeof(*l));
    }
    if (controller_ == static_cast<int32_t>(connId)) {
        controller_ = -1;
        controllerLost_.store(true);
    }
    xSemaphoreGive(mutex_);
    linkChanged_.store(true);
}

void BleManager::onWrite(BLECharacteristic* characteristic, ble_gap_conn_desc* desc) {
    int32_t connId = desc->conn_handle;
    xSemaphoreTake(mutex_, portMAX_DELAY);
    Link* l = findLink(static_cast<uint16_t>(connId));
    bool allowed = l != nullptr && !l->reject && !l->closing;
    if (allowed && controller_ < 0) {
        controller_ = connId;
        controllerEvent_.store(true);
    }
    bool isController = allowed && controller_ == connId;
    xSemaphoreGive(mutex_);
    if (!isController) {
        return;
    }
    uint8_t* data = characteristic->getData();
    size_t len = characteristic->getLength();
    if (data == nullptr || len == 0 || len > duckyesp::kMaxFrameBytes) {
        return;
    }
    if (len >= 3 && data[0] == duckyesp::kFrameMagic && data[2] == duckyesp::OP_ABORT) {
        device_.abortFromLink();
    }
    RxItem item;
    item.len = static_cast<uint16_t>(len);
    memcpy(item.data, data, len);
    xQueueSend(queue_, &item, 0);
}

void BleManager::poll(uint32_t now) {
    uint16_t rejectIds[kLinkSlots];
    size_t rejectCount = 0;
    xSemaphoreTake(mutex_, portMAX_DELAY);
    for (size_t i = 0; i < kLinkSlots; i++) {
        if (links_[i].used && links_[i].reject && !links_[i].closing) {
            links_[i].closing = true;
            rejectIds[rejectCount++] = links_[i].connId;
        }
    }
    xSemaphoreGive(mutex_);
    for (size_t i = 0; i < rejectCount; i++) {
        server_->disconnect(rejectIds[i]);
    }

    if (controllerLost_.exchange(false)) {
        RxItem drop;
        while (xQueueReceive(queue_, &drop, 0) == pdTRUE) {
        }
        protocol_.onDisconnected(now);
        advertiseUntil_ = now + duckyesp::kReconnectAdvertiseWindowMs;
        windowOpen_ = true;
    }
    if (controllerEvent_.exchange(false)) {
        protocol_.onConnected();
    }
    RxItem item;
    while (xQueueReceive(queue_, &item, 0) == pdTRUE) {
        protocol_.onFrame(item.data, item.len, now, *this);
    }

    if (linkChanged_.exchange(false) && advertising_) {
        stopAdvertising();
    }

    bool full = activeLinks() >= linkLimit();
    bool always = device_.config().connectionBehavior == 0;
    bool inWindow = windowOpen_ && static_cast<int32_t>(advertiseUntil_ - now) > 0;
    if (!inWindow) {
        windowOpen_ = false;
    }
    bool shouldAdvertise = !full && (always || inWindow);
    if (shouldAdvertise && !advertising_) {
        startAdvertising();
    } else if (!shouldAdvertise && advertising_) {
        stopAdvertising();
    }
}
