#include "state.h"
#include "effects.h"
#include <Preferences.h>

static const uint8_t STATE_VERSION = 2;

LightState gState;
static Preferences prefs;
static bool dirty = false;
static uint32_t lastChange = 0;

static void setDefaults() {
  gState.version = STATE_VERSION;
  // wie WLED-Preset "Default": Segment-Helligkeit x Gesamthelligkeit 128
  static const uint8_t bri[NUM_CHANNELS] = {59, 34, 12, 11};
  for (uint8_t i = 0; i < NUM_CHANNELS; i++) gState.ch[i] = {1, 8, bri[i]};
  gState.sync = 0;
  gState.startAnim = TR_FADE;   // WLED: 2 s Überblendung
  gState.startMs = 2000;
  gState.endAnim = TR_FADE;
  gState.endMs = 2000;
}

void stateBegin() {
  prefs.begin("ambiente", false);
  size_t len = prefs.getBytesLength("state");
  if (len == sizeof(LightState)) {
    prefs.getBytes("state", &gState, sizeof(LightState));
    if (gState.version == STATE_VERSION) {
      Serial.println("[state] letzter Zustand geladen");
      if (gState.sync) {
        // Sync gibt es nicht mehr: einmalig so übernehmen, wie es bisher aussah (alle wie Kanal 1)
        for (uint8_t i = 1; i < NUM_CHANNELS; i++) { gState.ch[i].presetId = gState.ch[0].presetId; gState.ch[i].on = gState.ch[0].on; }
        gState.sync = 0;
        dirty = true;
        stateSaveNow();
        Serial.println("[state] Sync aufgeloest");
      }
      return;
    }
  }
  setDefaults();
  Serial.println("[state] Standardwerte");
}

void stateChanged() {
  dirty = true;
  lastChange = millis();
}

void stateSaveNow() {
  if (!dirty) return;
  prefs.putBytes("state", &gState, sizeof(LightState));
  dirty = false;
  Serial.println("[state] gespeichert");
}

void stateLoop() {
  if (dirty && millis() - lastChange >= SAVE_DELAY_MS) stateSaveNow();
}

uint16_t gLedCount[NUM_CHANNELS];

void ledCountBegin() {
  if (!prefs.isKey("leds") || prefs.getBytesLength("leds") != sizeof(gLedCount) ||
      prefs.getBytes("leds", gLedCount, sizeof(gLedCount)) != sizeof(gLedCount)) {
    for (uint8_t i = 0; i < NUM_CHANNELS; i++) gLedCount[i] = LED_COUNT[i];
  }
  for (uint8_t i = 0; i < NUM_CHANNELS; i++)
    if (gLedCount[i] < 1 || gLedCount[i] > MAX_LEDS_PER_CHANNEL) gLedCount[i] = LED_COUNT[i];
}

bool ledCountSet(uint8_t ch, uint16_t n) {
  if (ch >= NUM_CHANNELS || n < 1 || n > MAX_LEDS_PER_CHANNEL) return false;
  gLedCount[ch] = n;
  prefs.putBytes("leds", gLedCount, sizeof(gLedCount));
  return true;
}

uint8_t gReverse[NUM_CHANNELS];

void reverseBegin() {
  if (!prefs.isKey("rev") || prefs.getBytesLength("rev") != sizeof(gReverse) ||
      prefs.getBytes("rev", gReverse, sizeof(gReverse)) != sizeof(gReverse)) {
    for (uint8_t i = 0; i < NUM_CHANNELS; i++) gReverse[i] = LED_REVERSE[i];
  }
}

bool reverseSet(uint8_t ch, bool on) {
  if (ch >= NUM_CHANNELS) return false;
  gReverse[ch] = on;
  prefs.putBytes("rev", gReverse, sizeof(gReverse));
  return true;
}
