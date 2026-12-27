#pragma once
#include <Arduino.h>
#include "config.h"

struct ChannelState {
  uint8_t on;          // 0/1
  uint8_t presetId;
  uint8_t brightness;  // 0..255
};

struct LightState {
  uint8_t      version;
  ChannelState ch[NUM_CHANNELS];
  uint8_t      sync;          // 1 = alle Kanäle wie Kanal 1
  uint8_t      startAnim;     // TransitionType
  uint16_t     startMs;
  uint8_t      endAnim;       // TransitionType
  uint16_t     endMs;
};

extern LightState gState;

void stateBegin();                 // laden oder Standardwerte
void stateChanged();               // merkt verzögertes Speichern vor
void stateLoop();                  // speichert nach SAVE_DELAY_MS
void stateSaveNow();               // sofort speichern (z. B. bei Zündung aus)
const ChannelState& effectiveChannel(uint8_t ch);

// LED-Anzahl je Kanal (einstellbar per Befehl "leds", eigener NVS-Eintrag)
extern uint16_t gLedCount[NUM_CHANNELS];
void ledCountBegin();                                // laden oder Werte aus config.h
bool ledCountSet(uint8_t ch, uint16_t n);           // ch 0..3, n 1..MAX_LEDS_PER_CHANNEL, speichert sofort   // Sync: Preset/an-aus von Kanal 1 (Helligkeit bleibt je Kanal)
