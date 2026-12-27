#pragma once
// Zugangsdaten (PIN, Hotspot-Passwort) stehen in include/secrets.h – nicht im Repository.
// Vorlage: include/secrets.example.h nach include/secrets.h kopieren und eigene Werte eintragen.
#if __has_include("secrets.h")
#include "secrets.h"
#elif defined(REQUIRE_SECRETS) && REQUIRE_SECRETS
#error "include/secrets.h fehlt: cp include/secrets.example.h include/secrets.h und eigene PIN und eigenes Passwort eintragen"
#else
#warning "include/secrets.h fehlt – es werden die oeffentlichen Beispielwerte aus secrets.example.h verwendet!"
#include "secrets.example.h"
#endif
// ---------------------------------------------------------------------------
// Hardware-Konfiguration. Werte fürs Auto aus der WLED-cfg.json übernommen.
// ---------------------------------------------------------------------------

#define NUM_CHANNELS 4

// Auto und Testaufbau sind gleich verdrahtet (aus WLED cfg.json: 4 Busse, WS281x, GRB).
// Kürzere LED-Stücke am Testaufbau sind kein Problem: überzählige Daten werden ignoriert.
static constexpr uint8_t  LED_PINS[NUM_CHANNELS]    = {26, 18, 19, 23};
static constexpr uint16_t LED_COUNT[NUM_CHANNELS]   = {5, 47, 90, 53};   // gesamt 195
static constexpr bool     LED_REVERSE[NUM_CHANNELS] = {false, true, false, false};
#define MAX_MILLIAMPS 850         // WLED-Strombegrenzung (maxpwr) – bewusst niedrig
#define IGNITION_PIN 22           // Eingang vom Arduino Pin 7 über PC817-Optokoppler
#define IGNITION_ACTIVE_LOW 1     // Optokoppler zieht GPIO 22 auf Masse = Zündung an

#define MAX_LEDS_PER_CHANNEL 300

// Zündsignal entprellen
#define IGNITION_DEBOUNCE_MS 50

// Arduino schaltet den ESP32 3 s nach Zündung aus ab (NACHLAUF_MS) – End-Animation muss vorher fertig sein
#define END_ANIM_MAX_MS 2500

// BOOT-Taste: 3 s halten = Hotspot für Firmware-Update einschalten
#define OTA_BUTTON_PIN 0

// Hotspot für Firmware-Updates
#define OTA_AP_SSID "Ambiente-ESP32"
#define OTA_TIMEOUT_MS (10UL * 60UL * 1000UL)

// Neue Firmware gilt nach dieser Laufzeit ohne Absturz als gut (sonst Rollback)
#define OTA_VALIDATE_AFTER_MS 30000

#define FRAME_MS 20                    // 50 Bilder/s
#define FADE_MS 1000                   // Überblendung beim Wechsel von Preset oder an/aus
#define SAVE_DELAY_MS 5000             // Zustand 5 s nach letzter Änderung speichern

// Bluetooth (BLE)
#define BLE_NAME "Ambiente"
// Neue Handys lassen sich nur kurz nach Zündung an koppeln; bereits gekoppelte verbinden sich jederzeit
#define BLE_PAIR_WINDOW_MS 60000       // Kopplungsfenster nach Zündung an
#define BLE_PAIR_MAX_FAILS 3           // danach schließt das Fenster vorzeitig
