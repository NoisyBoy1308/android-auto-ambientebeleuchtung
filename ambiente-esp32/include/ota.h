#pragma once
#include <Arduino.h>

// Firmware-Update über eigenen Hotspot:
//  - ArduinoOTA (PC: pio run -e testbank-ota -t upload)
//  - HTTP: POST http://192.168.4.1/update (Feld "firmware"), für die spätere App
void otaBegin();          // Rollback-Prüfung, ggf. Hotspot (OTA_ALWAYS_ON)
void otaEnable();         // Hotspot einschalten
void otaLoop();
bool otaActive();         // Hotspot an
bool otaInProgress();     // Upload läuft gerade
