#pragma once
#include <FastLED.h>

// Effekt-Typen der ersten Ausbaustufe
enum EffectType : uint8_t {
  FX_SOLID = 0,
  FX_GRADIENT,   // Farbverlauf, bei speed > 0 wandernd
  FX_BREATHE,
  FX_COMET,
  FX_RAINBOW,
  FX_COUNT
};

// Start-/End-Übergänge (werden über das laufende Bild gelegt)
enum TransitionType : uint8_t {
  TR_NONE = 0,
  TR_FADE,       // ein-/ausblenden
  TR_WIPE,       // vom Anfang zum Ende
  TR_CENTER,     // von der Mitte nach außen (Ende: von außen zur Mitte)
  TR_EDGES,      // von beiden Enden zur Mitte (Ende: umgekehrt)
  TR_COUNT
};

struct Preset {
  uint8_t  id;
  char     name[16];
  uint8_t  type;        // EffectType
  uint8_t  ncolors;     // 1..4
  CRGB     colors[4];
  uint8_t  speed;       // 0 = steht
  uint8_t  reverse;     // Richtung umkehren
  uint8_t  softness;    // Farbverlauf: 255 = weich über ganze Länge, klein = kurzer Übergang
};

// Eingebaute Presets (ids 0..99); eigene Presets per BLE: ids 100..131, im Flash gespeichert
extern const Preset BUILTIN_PRESETS[];
extern const uint8_t BUILTIN_PRESET_COUNT;
#define USER_PRESET_FIRST 100
#define USER_PRESET_MAX 32
void presetsBegin();                       // eigene Presets laden
const Preset* findPreset(uint8_t id);
uint8_t presetCount();                     // eingebaute + eigene
const Preset* presetAt(uint8_t index);     // zum Durchlaufen
bool presetStore(const Preset& p);         // eigenes Preset anlegen/ändern (id 100..131)
bool presetDelete(uint8_t id);

// Zeichnet einen Frame des Presets in leds[0..n)
void renderPreset(const Preset& p, uint32_t nowMs, CRGB* leds, uint16_t n);

// Maskiert das Bild für einen Übergang. progress 0..255 (0 = dunkel, 255 = voll sichtbar)
void applyTransition(uint8_t type, uint8_t progress, CRGB* leds, uint16_t n);

const char* transitionName(uint8_t type);
