#pragma once
#include <Arduino.h>
#include <FastLED.h>

// Firmware-Update per Bluetooth (aus der Handy-App)
//  1. "fwbegin <bytes> <sha256-hex>" über RX
//  2. Daten an die Characteristic FW (…0004): je Schreibvorgang 4 Byte Offset (little endian) + bis zu 240 Byte
//     Der ESP32 bestätigt mit {"t":"fw","rx":<bytes>} (alle 4 KB und am Ende),
//     bei Lücken mit {"t":"fw","rx":<bytes>,"resync":1} – die App sendet dann ab <bytes> weiter.
//  3. "fwend": Prüfsumme prüfen, Firmware aktivieren, 3× grün blinken, Neustart
//  "fwabort" bricht ab. Während der Übertragung atmen die LEDs blau, bei einem Fehler blinken sie 3× rot.

#define FW_PAYLOAD_MAX 240

enum FwPhase : uint8_t { FW_IDLE, FW_RECEIVING, FW_OK, FW_FAIL };

void fwInit();
void fwLoop();                                     // im loop aufrufen
void fwOnData(const uint8_t* data, size_t len);    // aus dem BLE-Callback (schreibt nicht in den Flash)
bool fwBegin(uint32_t size, const char* shaHex, String& err);
bool fwEnd(String& err);
void fwAbort();
FwPhase fwPhase();
// Zeichnet die Update-Anzeige. true = Anzeige aktiv (normales Bild nicht zeichnen)
bool fwRender(uint32_t now, CRGB* const* leds, const uint16_t* counts, uint8_t channels);
