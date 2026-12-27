#include "fwupdate.h"
#include "ble.h"
#include "ota.h"
#include <Update.h>
#include <mbedtls/sha256.h>

static const uint8_t  QUEUE_LEN = 48;            // ~12 KB Puffer zwischen BLE-Task und loop
static const uint32_t ACK_BYTES = 4096;          // Bestätigung alle 4 KB
static const uint32_t TIMEOUT_MS = 15000;        // ohne Daten: Abbruch
static const uint32_t BLINK_PERIOD = 600, BLINK_ON = 350, BLINK_COUNT = 3;
static const uint32_t SIGNAL_MS = BLINK_PERIOD * BLINK_COUNT + 200;

struct Chunk { uint32_t off; uint16_t len; uint8_t data[FW_PAYLOAD_MAX]; };

static QueueHandle_t queue = nullptr;
static volatile FwPhase phase = FW_IDLE;
static volatile bool overflow = false;
static uint32_t total = 0, received = 0, lastAck = 0, lastData = 0, phaseSince = 0;
static bool waitResync = false;
static uint8_t expected[32];
static mbedtls_sha256_context sha;

static void setPhase(FwPhase p) { phase = p; phaseSince = millis(); }

static void notify(const String& s) { bleSend(s + "\n"); }

static void fail(const char* why) {
  if (phase == FW_RECEIVING) Update.abort();
  mbedtls_sha256_free(&sha);
  Serial.printf("[fw] Fehler: %s\n", why);
  notify(String("{\"t\":\"fw\",\"err\":\"") + why + "\"}");
  setPhase(FW_FAIL);
}

void fwInit() { queue = xQueueCreate(QUEUE_LEN, sizeof(Chunk)); }

void fwOnData(const uint8_t* d, size_t n) {
  if (phase != FW_RECEIVING || !queue || n < 5 || n > 4 + FW_PAYLOAD_MAX) return;
  Chunk c;
  memcpy(&c.off, d, 4);
  c.len = n - 4;
  memcpy(c.data, d + 4, c.len);
  if (xQueueSend(queue, &c, 0) != pdTRUE) overflow = true;
}

static bool parseHex(const char* s, uint8_t* out, size_t n) {
  if (!s || strlen(s) != n * 2) return false;
  for (size_t i = 0; i < n; i++) {
    char b[3] = {s[2 * i], s[2 * i + 1], 0};
    char* e;
    out[i] = strtoul(b, &e, 16);
    if (*e) return false;
  }
  return true;
}

bool fwBegin(uint32_t size, const char* shaHex, String& err) {
  if (phase == FW_RECEIVING) fwAbort();
  if (otaInProgress()) { err = "Update ueber Hotspot laeuft"; return false; }
  if (!parseHex(shaHex, expected, 32)) { err = "Pruefsumme ungueltig"; return false; }
  if (size == 0 || !Update.begin(size)) { err = "zu gross oder Flash-Fehler"; return false; }
  mbedtls_sha256_init(&sha);
  mbedtls_sha256_starts(&sha, 0);
  xQueueReset(queue);
  overflow = false; waitResync = false;
  total = size; received = 0; lastAck = 0; lastData = millis();
  setPhase(FW_RECEIVING);
  Serial.printf("[fw] Update per Bluetooth: %u Bytes\n", size);
  return true;
}

static void drain() {
  Chunk c;
  while (phase == FW_RECEIVING && xQueueReceive(queue, &c, 0) == pdTRUE) {
    if (c.off < received) continue;             // schon erhalten (Wiederholung nach resync)
    if (c.off > received) {                     // Lücke (Puffer war voll)
      if (!waitResync) {
        waitResync = true;
        notify(String("{\"t\":\"fw\",\"rx\":") + received + ",\"resync\":1}");
      }
      continue;
    }
    waitResync = false;
    if (received + c.len > total) { fail("zu viele Daten"); return; }
    if (Update.write(c.data, c.len) != c.len) { fail("Schreibfehler"); return; }
    mbedtls_sha256_update(&sha, c.data, c.len);
    received += c.len;
    lastData = millis();
  }
  if (phase != FW_RECEIVING) return;
  if (overflow && !waitResync) {                // verworfene Daten: ab hier neu senden lassen
    overflow = false;
    waitResync = true;
    notify(String("{\"t\":\"fw\",\"rx\":") + received + ",\"resync\":1}");
  }
  if (received - lastAck >= ACK_BYTES || (received == total && lastAck != received)) {
    lastAck = received;
    notify(String("{\"t\":\"fw\",\"rx\":") + received + "}");
  }
}

bool fwEnd(String& err) {
  if (phase != FW_RECEIVING) { err = "kein Update aktiv"; return false; }
  drain();
  if (phase != FW_RECEIVING) { err = "Update abgebrochen"; return false; }
  if (received != total) { err = "Daten unvollstaendig"; return false; }
  uint8_t got[32];
  mbedtls_sha256_finish(&sha, got);
  mbedtls_sha256_free(&sha);
  if (memcmp(got, expected, 32) != 0) { fail("Pruefsumme falsch"); err = "Pruefsumme falsch"; return false; }
  if (!Update.end(true)) { setPhase(FW_RECEIVING); fail("Aktivieren fehlgeschlagen"); err = "Aktivieren fehlgeschlagen"; return false; }
  Serial.println("[fw] Update erfolgreich, Neustart nach Bestaetigung");
  notify("{\"t\":\"fw\",\"done\":1}");
  setPhase(FW_OK);
  return true;
}

void fwAbort() {
  if (phase != FW_RECEIVING) return;
  Update.abort();
  mbedtls_sha256_free(&sha);
  Serial.println("[fw] abgebrochen");
  setPhase(FW_IDLE);
}

void fwLoop() {
  switch (phase) {
    case FW_RECEIVING:
      drain();
      if (phase != FW_RECEIVING) break;
      if (!bleConnected()) fail("Verbindung getrennt");
      else if (millis() - lastData > TIMEOUT_MS) fail("Zeitueberschreitung");
      break;
    case FW_OK:
      if (millis() - phaseSince >= SIGNAL_MS) { delay(100); ESP.restart(); }
      break;
    case FW_FAIL:
      if (millis() - phaseSince >= SIGNAL_MS) setPhase(FW_IDLE);
      break;
    default: break;
  }
}

FwPhase fwPhase() { return phase; }

bool fwRender(uint32_t now, CRGB* const* leds, const uint16_t* counts, uint8_t channels) {
  CRGB color;
  if (phase == FW_RECEIVING) {
    uint8_t v = 20 + scale8(sin8((now / 8) & 0xFF), 150);     // blau atmen, ~2 s pro Atemzug
    color = CRGB(0, 0, v);
  } else if (phase == FW_OK || phase == FW_FAIL) {
    uint32_t t = now - phaseSince;
    bool on = t < BLINK_PERIOD * BLINK_COUNT && (t % BLINK_PERIOD) < BLINK_ON;
    color = !on ? CRGB::Black : (phase == FW_OK ? CRGB(0, 170, 0) : CRGB(170, 0, 0));
  } else {
    return false;
  }
  for (uint8_t c = 0; c < channels; c++) fill_solid(leds[c], counts[c], color);
  FastLED.show();
  return true;
}
