// Eingebaute und eigene Presets. Eigene Presets kommen per BLE ("pset") und liegen im NVS.
#include "effects.h"
#include <Preferences.h>

static Preset userPresets[USER_PRESET_MAX];
static bool userUsed[USER_PRESET_MAX];
static Preferences pp;

static String key(uint8_t id) { return String("p") + id; }

void presetsBegin() {
  pp.begin("presets", false);
  uint8_t n = 0;
  for (uint8_t i = 0; i < USER_PRESET_MAX; i++) {
    uint8_t id = USER_PRESET_FIRST + i;
    userUsed[i] = pp.isKey(key(id).c_str()) && pp.getBytesLength(key(id).c_str()) == sizeof(Preset) &&
                  pp.getBytes(key(id).c_str(), &userPresets[i], sizeof(Preset)) == sizeof(Preset) &&
                  userPresets[i].id == id;
    if (userUsed[i]) n++;
  }
  Serial.printf("[presets] %u eingebaut, %u eigene\n", BUILTIN_PRESET_COUNT, n);
}

const Preset* findPreset(uint8_t id) {
  for (uint8_t i = 0; i < BUILTIN_PRESET_COUNT; i++)
    if (BUILTIN_PRESETS[i].id == id) return &BUILTIN_PRESETS[i];
  if (id >= USER_PRESET_FIRST && id < USER_PRESET_FIRST + USER_PRESET_MAX && userUsed[id - USER_PRESET_FIRST])
    return &userPresets[id - USER_PRESET_FIRST];
  return nullptr;
}

uint8_t presetCount() {
  uint8_t n = BUILTIN_PRESET_COUNT;
  for (uint8_t i = 0; i < USER_PRESET_MAX; i++) n += userUsed[i];
  return n;
}

const Preset* presetAt(uint8_t index) {
  if (index < BUILTIN_PRESET_COUNT) return &BUILTIN_PRESETS[index];
  index -= BUILTIN_PRESET_COUNT;
  for (uint8_t i = 0; i < USER_PRESET_MAX; i++)
    if (userUsed[i] && index-- == 0) return &userPresets[i];
  return nullptr;
}

bool presetStore(const Preset& p) {
  if (p.id < USER_PRESET_FIRST || p.id >= USER_PRESET_FIRST + USER_PRESET_MAX || p.type >= FX_COUNT) return false;
  uint8_t i = p.id - USER_PRESET_FIRST;
  userPresets[i] = p;
  userPresets[i].name[sizeof(p.name) - 1] = 0;
  userUsed[i] = true;
  return pp.putBytes(key(p.id).c_str(), &userPresets[i], sizeof(Preset)) == sizeof(Preset);
}

bool presetDelete(uint8_t id) {
  if (!findPreset(id) || id < USER_PRESET_FIRST) return false;
  userUsed[id - USER_PRESET_FIRST] = false;
  pp.remove(key(id).c_str());
  return true;
}
