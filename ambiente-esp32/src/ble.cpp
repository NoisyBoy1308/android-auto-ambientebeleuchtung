#include "ble.h"
#include "config.h"
#include <NimBLEDevice.h>

// Eigene UUIDs des Ambiente-Dienstes
#define SVC_UUID "8a1c0001-5b6e-4f43-9d2a-6d1f0a7e0001"
#define RX_UUID  "8a1c0002-5b6e-4f43-9d2a-6d1f0a7e0001"
#define TX_UUID  "8a1c0003-5b6e-4f43-9d2a-6d1f0a7e0001"

static NimBLEServer* server = nullptr;
static NimBLECharacteristic* tx = nullptr;
static QueueHandle_t rxQueue = nullptr;
static volatile uint16_t mtu = 23;
static const size_t RX_LINE_LEN = 256;

class ServerCb : public NimBLEServerCallbacks {
  void onConnect(NimBLEServer* s, ble_gap_conn_desc* desc) override {
    mtu = 23;
    Serial.println("[ble] verbunden");
  }
  void onDisconnect(NimBLEServer* s) override {
    Serial.println("[ble] getrennt");   // Werbung startet automatisch wieder
  }
  void onMTUChange(uint16_t m, ble_gap_conn_desc* desc) override { mtu = m; }
  uint32_t onPassKeyRequest() override { return BLE_PASSKEY; }
  void onAuthenticationComplete(ble_gap_conn_desc* desc) override {
    if (!desc->sec_state.encrypted) {
      Serial.println("[ble] Koppeln fehlgeschlagen");
      NimBLEDevice::getServer()->disconnect(desc->conn_handle);
    } else {
      Serial.println("[ble] gekoppelt");
    }
  }
};

class RxCb : public NimBLECharacteristicCallbacks {
  void onWrite(NimBLECharacteristic* c) override {
    std::string v = c->getValue();
    // mehrere Zeilen in einem Schreibvorgang erlaubt
    size_t start = 0;
    while (start < v.size()) {
      size_t end = v.find('\n', start);
      if (end == std::string::npos) end = v.size();
      if (end > start) {
        char buf[RX_LINE_LEN] = {0};
        strncpy(buf, v.c_str() + start, std::min<size_t>(end - start, RX_LINE_LEN - 1));
        xQueueSend(rxQueue, buf, 0);
      }
      start = end + 1;
    }
  }
};

void bleBegin() {
  rxQueue = xQueueCreate(8, RX_LINE_LEN);
  NimBLEDevice::init(BLE_NAME);
  NimBLEDevice::setPower(ESP_PWR_LVL_P9);
  NimBLEDevice::setMTU(247);
  NimBLEDevice::setSecurityAuth(true, true, true);         // Bonding, MITM, Secure Connections
  NimBLEDevice::setSecurityPasskey(BLE_PASSKEY);
  NimBLEDevice::setSecurityIOCap(BLE_HS_IO_DISPLAY_ONLY);  // Handy fragt die PIN ab

  server = NimBLEDevice::createServer();
  server->setCallbacks(new ServerCb());
  NimBLEService* svc = server->createService(SVC_UUID);
  NimBLECharacteristic* rx = svc->createCharacteristic(
      RX_UUID, NIMBLE_PROPERTY::WRITE | NIMBLE_PROPERTY::WRITE_NR | NIMBLE_PROPERTY::WRITE_ENC | NIMBLE_PROPERTY::WRITE_AUTHEN,
      RX_LINE_LEN);
  rx->setCallbacks(new RxCb());
  tx = svc->createCharacteristic(
      TX_UUID, NIMBLE_PROPERTY::NOTIFY | NIMBLE_PROPERTY::READ | NIMBLE_PROPERTY::READ_ENC | NIMBLE_PROPERTY::READ_AUTHEN);
  svc->start();

  NimBLEAdvertising* adv = NimBLEDevice::getAdvertising();
  adv->addServiceUUID(SVC_UUID);
  adv->setScanResponse(true);
  adv->start();
  Serial.printf("[ble] bereit als \"%s\"\n", BLE_NAME);
}

bool bleConnected() { return server && server->getConnectedCount() > 0; }

bool blePopCommand(String& line) {
  char buf[RX_LINE_LEN];
  if (!rxQueue || xQueueReceive(rxQueue, buf, 0) != pdTRUE) return false;
  line = buf;
  return true;
}

void bleSend(const String& text) {
  if (!bleConnected() || !text.length()) return;
  size_t chunk = max<int>(20, (int)mtu - 3);
  for (size_t i = 0; i < text.length(); i += chunk) {
    size_t len = min(chunk, text.length() - i);
    tx->setValue((const uint8_t*)text.c_str() + i, len);
    tx->notify();
    delay(4);   // Puffer des Stacks nicht überlaufen lassen
  }
}

void bleUnpairAll() { NimBLEDevice::deleteAllBonds(); }
