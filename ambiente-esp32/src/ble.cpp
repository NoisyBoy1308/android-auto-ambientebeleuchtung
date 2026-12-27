#include "ble.h"
#include "config.h"
#include "fwupdate.h"
#include <NimBLEDevice.h>

// Eigene UUIDs des Ambiente-Dienstes
#define SVC_UUID "8a1c0001-5b6e-4f43-9d2a-6d1f0a7e0001"
#define RX_UUID  "8a1c0002-5b6e-4f43-9d2a-6d1f0a7e0001"
#define TX_UUID  "8a1c0003-5b6e-4f43-9d2a-6d1f0a7e0001"
#define FW_UUID  "8a1c0004-5b6e-4f43-9d2a-6d1f0a7e0001"   // Firmware-Daten

static NimBLEServer* server = nullptr;
static NimBLECharacteristic* tx = nullptr;
static QueueHandle_t rxQueue = nullptr;
static volatile uint16_t mtu = 23;
static const size_t RX_LINE_LEN = 256;

// Kopplungsfenster: nur kurz nach Zündung an dürfen sich neue Handys koppeln
static volatile bool pairOpen = false;
static volatile uint32_t pairOpenedAt = 0;
static volatile uint8_t pairFails = 0;
static volatile bool rejectPending = false;

static void closePairing(const char* why) {
  if (!pairOpen) return;
  pairOpen = false;
  Serial.printf("[ble] Kopplungsfenster zu (%s)\n", why);
}

class ServerCb : public NimBLEServerCallbacks {
  void onConnect(NimBLEServer* s, ble_gap_conn_desc* desc) override {
    mtu = 23;
    Serial.println("[ble] verbunden");
  }
  void onDisconnect(NimBLEServer* s) override {
    Serial.println("[ble] getrennt");   // Werbung startet automatisch wieder
  }
  void onMTUChange(uint16_t m, ble_gap_conn_desc* desc) override { mtu = m; }
  // Wird nur bei einer neuen Kopplung aufgerufen (nicht beim Verbinden eines gekoppelten Handys)
  uint32_t onPassKeyRequest() override {
    if (pairOpen) return BLE_PASSKEY;
    // Fenster zu: zufällige PIN, damit die Kopplung sicher scheitert, danach trennen
    Serial.println("[ble] Kopplung abgelehnt (Fenster zu)");
    rejectPending = true;
    uint32_t pk;
    do { pk = esp_random() % 1000000; } while (pk == BLE_PASSKEY);
    return pk;
  }
  void onAuthenticationComplete(ble_gap_conn_desc* desc) override {
    if (!desc->sec_state.encrypted) {
      Serial.println("[ble] Koppeln fehlgeschlagen");
      if (pairOpen && ++pairFails >= BLE_PAIR_MAX_FAILS) closePairing("zu viele Fehlversuche");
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

class FwCb : public NimBLECharacteristicCallbacks {
  void onWrite(NimBLECharacteristic* c) override {
    std::string v = c->getValue();
    fwOnData((const uint8_t*)v.data(), v.size());
  }
};

void bleBegin() {
  rxQueue = xQueueCreate(8, RX_LINE_LEN);
  NimBLEDevice::init(BLE_NAME);
  NimBLEDevice::setPower(ESP_PWR_LVL_P9);
  NimBLEDevice::setMTU(247);
  NimBLEDevice::setSecurityAuth(true, true, true);         // Bonding, MITM, Secure Connections
  // Keine feste PIN setzen: NimBLE fragt sie dann bei jeder neuen Kopplung über onPassKeyRequest ab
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
  NimBLECharacteristic* fw = svc->createCharacteristic(
      FW_UUID, NIMBLE_PROPERTY::WRITE | NIMBLE_PROPERTY::WRITE_NR | NIMBLE_PROPERTY::WRITE_ENC | NIMBLE_PROPERTY::WRITE_AUTHEN,
      4 + FW_PAYLOAD_MAX);
  fw->setCallbacks(new FwCb());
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

void bleOpenPairing() {
  pairOpen = true;
  pairOpenedAt = millis();
  pairFails = 0;
  Serial.printf("[ble] Kopplungsfenster offen (%lu s)\n", (unsigned long)(BLE_PAIR_WINDOW_MS / 1000));
}

bool blePairingOpen() { return pairOpen; }

void bleLoop() {
  if (pairOpen && millis() - pairOpenedAt >= BLE_PAIR_WINDOW_MS) closePairing("Zeit abgelaufen");
  if (rejectPending && server) {
    rejectPending = false;
    // alle noch unverschlüsselten Verbindungen trennen (abgelehnte Kopplung)
    for (uint16_t h : server->getPeerDevices()) {
      ble_gap_conn_desc d;
      if (ble_gap_conn_find(h, &d) == 0 && !d.sec_state.encrypted) server->disconnect(h);
    }
  }
}
