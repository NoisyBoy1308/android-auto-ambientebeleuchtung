// Ambientebeleuchtung – Firmware Phase 2
// 4 Kanäle WS2812B, Presets, Zustand speichern, Zündsignal, Start-/End-Animation, OTA, Bluetooth
#include <Arduino.h>
#include <FastLED.h>
#include "config.h"
#include "effects.h"
#include "state.h"
#include "ota.h"
#include "ble.h"
#include "fwupdate.h"
#include "version.h"

static CRGB leds[NUM_CHANNELS][MAX_LEDS_PER_CHANNEL];
static CRGB* const ledPtrs[NUM_CHANNELS] = {leds[0], leds[1], leds[2], leds[3]};

// Kennung in der firmware.bin, aus der die App die Version der mitgelieferten Firmware liest
static const char FW_MARK[] = "AMBIENTE_FW_VERSION=" FW_STR(FW_VERSION) ";";

enum Mode : uint8_t { MODE_REST, MODE_START, MODE_RUN, MODE_END };
static Mode mode = MODE_REST;
static uint32_t modeSince = 0;
static const char* MODE_NAMES[] = {"Ruhe", "Start", "Betrieb", "Ende"};

static bool ignition = false;
static bool ignRaw = false;
static uint32_t ignChangedAt = 0;

static void setMode(Mode m) {
  mode = m;
  modeSince = millis();
  Serial.printf("[mode] %s\n", MODE_NAMES[m]);
}

void setIgnition(bool on);

// ---------------------------------------------------------------- Zündsignal
static void readIgnition() {
  bool raw = digitalRead(IGNITION_PIN) == (IGNITION_ACTIVE_LOW ? LOW : HIGH);
  if (raw != ignRaw) { ignRaw = raw; ignChangedAt = millis(); }
  if (raw != ignition && millis() - ignChangedAt >= IGNITION_DEBOUNCE_MS) setIgnition(raw);
}

void setIgnition(bool on) {
  ignition = on;
  Serial.printf("[ign] Zuendung %s\n", on ? "an" : "aus");
  if (on) {
    bleOpenPairing();
    if (mode == MODE_REST || mode == MODE_END) setMode(MODE_START);
  } else {
    stateSaveNow();
    if (mode == MODE_RUN || mode == MODE_START) setMode(MODE_END);
  }
}

// ---------------------------------------------------------------- BOOT-Taste
static void readOtaButton() {
  static uint32_t pressedAt = 0;
  bool pressed = digitalRead(OTA_BUTTON_PIN) == LOW;
  if (!pressed) { pressedAt = 0; return; }
  if (pressedAt == 0) pressedAt = millis();
  else if (millis() - pressedAt > 3000 && !otaActive()) otaEnable();
}

// ---------------------------------------------------------------- Rendern
// Weiche Überblendung beim Wechsel von Preset oder an/aus im Betrieb
struct ChannelFade { uint8_t lastPreset, lastOn, fromPreset, fromOn; uint32_t since; bool active; };
static ChannelFade fades[NUM_CHANNELS];
static CRGB fadeBuf[MAX_LEDS_PER_CHANNEL];

static void fadeBegin() {
  for (uint8_t c = 0; c < NUM_CHANNELS; c++) {
    fades[c] = {gState.ch[c].presetId, gState.ch[c].on, 0, 0, 0, false};
  }
}

// Ein Kanal mit Preset, an/aus und Helligkeit (ohne Start-/End-Animation und Richtung)
static void renderChannel(uint8_t c, uint8_t presetId, bool on, uint32_t now, CRGB* out, uint16_t n) {
  const Preset* p = findPreset(presetId);
  if (!on || !p) { fill_solid(out, n, CRGB::Black); return; }
  renderPreset(*p, now, out, n);
  for (uint16_t i = 0; i < n; i++) out[i].nscale8_video(gState.ch[c].brightness);   // Helligkeit immer je Kanal
}

static void render() {
  uint32_t now = millis();
  if (fwRender(now, ledPtrs, gLedCount, NUM_CHANNELS)) return;   // Update per Bluetooth: blau atmen / grün blinken
  uint32_t t = now - modeSince;
  uint8_t progress = 255;
  uint8_t tr = TR_NONE;

  if (mode == MODE_REST || otaInProgress()) {
    FastLED.clear(true);
    return;
  }
  if (mode == MODE_START) {
    tr = gState.startAnim;
    uint16_t d = max<uint16_t>(gState.startMs, 1);
    if (t >= d) { setMode(MODE_RUN); }
    else progress = (uint32_t)t * 255 / d;
  } else if (mode == MODE_END) {
    tr = gState.endAnim;
    uint16_t d = constrain(gState.endMs, 1, END_ANIM_MAX_MS);
    if (t >= d) { setMode(MODE_REST); FastLED.clear(true); return; }
    progress = 255 - (uint32_t)t * 255 / d;
  }

  for (uint8_t c = 0; c < NUM_CHANNELS; c++) {
    uint16_t n = gLedCount[c];
    const ChannelState& cs = gState.ch[c];
    ChannelFade& f = fades[c];
    if (cs.presetId != f.lastPreset || cs.on != f.lastOn) {
      // nur im Betrieb überblenden; in Start/Ende übernimmt die Animation
      f.active = mode == MODE_RUN && FADE_MS > 0;
      f.fromPreset = f.lastPreset; f.fromOn = f.lastOn; f.since = now;
      f.lastPreset = cs.presetId; f.lastOn = cs.on;
    }
    renderChannel(c, cs.presetId, cs.on, now, leds[c], n);
    if (f.active) {
      uint32_t ft = now - f.since;
      if (ft >= FADE_MS || mode != MODE_RUN) f.active = false;
      else {
        renderChannel(c, f.fromPreset, f.fromOn, now, fadeBuf, n);
        uint8_t amt = ease8InOutQuad((uint32_t)ft * 255 / FADE_MS);
        for (uint16_t i = 0; i < n; i++) leds[c][i] = blend(fadeBuf[i], leds[c][i], amt);
      }
    }
    if (mode == MODE_START || mode == MODE_END) applyTransition(tr, progress, leds[c], n);
    if (gReverse[c]) for (uint16_t i = 0; i < n / 2; i++) { CRGB tmp = leds[c][i]; leds[c][i] = leds[c][n - 1 - i]; leds[c][n - 1 - i] = tmp; }
  }
  FastLED.show();
}

// ---------------------------------------------------------------- Befehle (seriell und BLE)
static void printStatus(Print& out) {
  out.printf("%s\n", FW_MARK);
  out.printf("Modus %s, Zuendung %s, OTA %s, BLE %s, Kopplung %s\n", MODE_NAMES[mode],
             ignition ? "an" : "aus", otaActive() ? "an" : "aus",
             bleConnected() ? "verbunden" : "frei", blePairingOpen() ? "offen" : "zu");
  for (uint8_t c = 0; c < NUM_CHANNELS; c++) {
    const ChannelState& cs = gState.ch[c];
    const Preset* p = findPreset(cs.presetId);
    out.printf("  K%u: %s, Preset %u (%s), Helligkeit %u, %u LEDs%s\n", c + 1, cs.on ? "an" : "aus",
               cs.presetId, p ? p->name : "?", cs.brightness, gLedCount[c], gReverse[c] ? ", umgekehrt" : "");
  }
  out.printf("  Start: %s %u ms, Ende: %s %u ms\n", transitionName(gState.startAnim), gState.startMs,
             transitionName(gState.endAnim), gState.endMs);
}

static void printStateJson(Print& out) {
  out.printf("{\"t\":\"state\",\"fw\":%u,\"mode\":%u,\"ign\":%u,\"sync\":%u,\"ota\":%u,\"ch\":[", FW_VERSION,
             mode, ignition, 0, otaActive());
  for (uint8_t c = 0; c < NUM_CHANNELS; c++)
    out.printf("%s{\"on\":%u,\"p\":%u,\"bri\":%u,\"n\":%u,\"r\":%u}", c ? "," : "", gState.ch[c].on, gState.ch[c].presetId,
               gState.ch[c].brightness, gLedCount[c], gReverse[c]);
  out.printf("],\"start\":{\"a\":%u,\"ms\":%u},\"end\":{\"a\":%u,\"ms\":%u}}\n", gState.startAnim, gState.startMs,
             gState.endAnim, gState.endMs);
}

static void printPresetJson(Print& out, const Preset& p) {
  out.printf("{\"t\":\"preset\",\"id\":%u,\"name\":\"%s\",\"type\":%u,\"speed\":%u,\"rev\":%u,\"soft\":%u,\"own\":%u,\"colors\":[",
             p.id, p.name, p.type, p.speed, p.reverse, p.softness, p.id >= USER_PRESET_FIRST);
  for (uint8_t i = 0; i < p.ncolors && i < 4; i++)
    out.printf("%s\"%02X%02X%02X\"", i ? "," : "", p.colors[i].r, p.colors[i].g, p.colors[i].b);
  out.print("]}\n");
}

static void printHelp(Print& out) {
  out.print(
    "Befehle (Kanal 0 = alle):\n"
    "  status | presets | help\n"
    "  state | plist        Zustand / Presets als JSON (fuer die App)\n"
    "  ign 1|0              Zuendung simulieren\n"
    "  preset <k> <id>      Preset setzen\n"
    "  bri <k> <0-255>      Helligkeit\n"
    "  power <k> 1|0        an/aus\n"
    "  rev <k> 1|0          Richtung eines Kanals umkehren\n"
    "  start <typ> <ms>     Start-Animation (0 keine,1 Blende,2 Wischen,3 Mitte,4 Raender)\n"
    "  end <typ> <ms>       End-Animation\n"
    "  pset <id> <typ> <speed> <rev> <soft> <RRGGBB,..> <Name>   eigenes Preset (id 100-131)\n"
    "  pdel <id>            eigenes Preset loeschen\n"
    "  leds <k 1-4> <anzahl> LED-Anzahl eines Kanals (1-300)\n"
    "  ota                  Hotspot fuer Firmware-Update einschalten\n"
    "  unpair               alle gekoppelten Handys vergessen\n"
    "  pair                 Kopplungsfenster oeffnen (nur ueber USB)\n"
    "  fwbegin/fwend/fwabort Firmware-Update per Bluetooth (App)\n");
}

// Wendet f auf Kanal k (1..4) oder alle (0) an
template <typename F> static bool forChannels(int k, F f) {
  if (k == 0) for (uint8_t c = 0; c < NUM_CHANNELS; c++) f(gState.ch[c]);
  else if (k >= 1 && k <= NUM_CHANNELS) f(gState.ch[k - 1]);
  else return false;
  return true;
}

// "pset 100 1 0 0 24 0000FF,FF0000 Mein Verlauf"
static bool parsePreset(const char* args, Preset& p) {
  int id, type, speed, rev, soft, used = 0;
  char cols[40] = {0};
  if (sscanf(args, "%d %d %d %d %d %39s %n", &id, &type, &speed, &rev, &soft, cols, &used) < 6) return false;
  memset(&p, 0, sizeof(p));
  p.id = id; p.type = type; p.speed = constrain(speed, 0, 255); p.reverse = rev != 0; p.softness = constrain(soft, 0, 255);
  char* save = nullptr;
  for (char* tok = strtok_r(cols, ",", &save); tok && p.ncolors < 4; tok = strtok_r(nullptr, ",", &save)) {
    if (strlen(tok) != 6) return false;
    uint32_t v = strtoul(tok, nullptr, 16);
    p.colors[p.ncolors++] = CRGB(v >> 16, (v >> 8) & 0xFF, v & 0xFF);
  }
  const char* name = used ? args + used : "";
  size_t j = 0;
  for (; *name && j < sizeof(p.name) - 1; name++) p.name[j++] = (*name == '"' || *name == '\\' || *name < 32) ? '_' : *name;
  if (!j) snprintf(p.name, sizeof(p.name), "Preset %d", id);
  return p.type < FX_COUNT && (p.ncolors > 0 || p.type == FX_RAINBOW);
}

// json = Antworten für die App (BLE) als JSON-Zeilen
static void handleCommand(String line, Print& out, bool json) {
  line.trim();
  if (!line.length()) return;
  int a = 0, b = 0;
  char cmd[16] = {0};
  int n = sscanf(line.c_str(), "%15s %d %d", cmd, &a, &b);
  for (char* q = cmd; *q; q++) *q = tolower(*q);   // "Power" (Autokorrektur) = "power"
  String c(cmd);
  bool ok = true, quiet = false;
  String err;

  if (c == "status") { printStatus(out); quiet = true; }
  else if (c == "help") { printHelp(out); quiet = true; }
  else if (c == "state") { printStateJson(out); quiet = true; }
  else if (c == "presets") {
    for (uint8_t i = 0; i < presetCount(); i++) out.printf("  %u: %s\n", presetAt(i)->id, presetAt(i)->name);
    quiet = true;
  }
  else if (c == "plist") {
    for (uint8_t i = 0; i < presetCount(); i++) printPresetJson(out, *presetAt(i));
    out.print("{\"t\":\"plist_end\"}\n");
    quiet = true;
  }
  else if (c == "ign" && n >= 2) setIgnition(a != 0);
  else if (c == "preset" && n >= 3) {
    ok = findPreset(b) && forChannels(a, [&](ChannelState& s) { s.presetId = b; s.on = 1; });
    if (ok) stateChanged(); else err = "Kanal oder Preset unbekannt";
  }
  else if (c == "bri" && n >= 3) {
    ok = forChannels(a, [&](ChannelState& s) { s.brightness = constrain(b, 0, 255); });
    if (ok) stateChanged(); else err = "Kanal unbekannt";
  }
  else if (c == "power" && n >= 3) {
    ok = forChannels(a, [&](ChannelState& s) { s.on = b != 0; });
    if (ok) stateChanged(); else err = "Kanal unbekannt";
  }
  else if (c == "start" && n >= 3 && a >= 0 && a < TR_COUNT) { gState.startAnim = a; gState.startMs = constrain(b, 0, 10000); stateChanged(); }
  else if (c == "end" && n >= 3 && a >= 0 && a < TR_COUNT) { gState.endAnim = a; gState.endMs = constrain(b, 0, END_ANIM_MAX_MS); stateChanged(); }
  else if (c == "pset") {
    Preset p;
    ok = parsePreset(line.c_str() + 4, p) && presetStore(p);
    if (ok && json) printPresetJson(out, p);
    if (!ok) err = "Preset ungueltig (id 100-131, Farben RRGGBB)";
  }
  else if (c == "pdel" && n >= 2) {
    ok = presetDelete(a);
    if (ok) {   // Kanäle mit diesem Preset auf "Standard" zurück
      for (uint8_t k = 0; k < NUM_CHANNELS; k++) if (gState.ch[k].presetId == a) gState.ch[k].presetId = 8;
      stateChanged();
    } else err = "nur eigene Presets loeschbar";
  }
  else if (c == "leds" && n >= 3) {
    ok = a >= 1 && a <= NUM_CHANNELS && b >= 1 && b <= MAX_LEDS_PER_CHANNEL;
    if (ok) {
      uint8_t k = a - 1;
      fill_solid(leds[k], MAX_LEDS_PER_CHANNEL, CRGB::Black);   // alte Länge dunkel schalten
      FastLED[k].setLeds(leds[k], max<uint16_t>(gLedCount[k], b));
      FastLED.show();
      ledCountSet(k, b);
      FastLED[k].setLeds(leds[k], b);
    } else err = "Kanal 1-4, Anzahl 1-300";
  }
  else if (c == "rev" && n >= 3) {
    ok = a >= 1 && a <= NUM_CHANNELS && reverseSet(a - 1, b != 0);
    if (!ok) err = "Kanal 1-4";
  }
  else if (c == "ota") otaEnable();
  else if (c == "fwbegin") {
    unsigned long size = 0;
    char hex[65] = {0};
    ok = sscanf(line.c_str(), "%*s %lu %64s", &size, hex) == 2 && fwBegin(size, hex, err);
    if (!ok && !err.length()) err = "fwbegin <bytes> <sha256>";
  }
  else if (c == "fwend") ok = fwEnd(err);
  else if (c == "fwabort") fwAbort();
  else if (c == "unpair") bleUnpairAll();
  else if (c == "pair" && !json) bleOpenPairing();   // nur über USB: Kopplungsfenster von Hand öffnen
  else { ok = false; err = "unbekannter Befehl"; }

  if (quiet) return;
  if (json) {
    if (ok) out.printf("{\"t\":\"ok\",\"cmd\":\"%s\"}\n", cmd);
    else out.printf("{\"t\":\"err\",\"cmd\":\"%s\",\"msg\":\"%s\"}\n", cmd, err.c_str());
  } else {
    out.println(ok ? "ok" : ("? " + err + " – 'help' zeigt die Befehle").c_str());
  }
}

static void readSerial() {
  static String buf;
  while (Serial.available()) {
    char ch = Serial.read();
    if (ch == '\n' || ch == '\r') { handleCommand(buf, Serial, false); buf = ""; }
    else if (buf.length() < 200) buf += ch;
  }
}

// Sammelt Ausgaben für BLE
class StringPrint : public Print {
 public:
  String s;
  size_t write(uint8_t c) override { s += (char)c; return 1; }
};

static void serviceBle() {
  String line;
  while (blePopCommand(line)) {
    StringPrint out;
    handleCommand(line, out, true);
    bleSend(out.s);
  }
  // Zustand bei jeder Änderung an die App melden
  static uint32_t lastCheck = 0;
  static String lastSent;
  static bool wasConnected = false;
  if (millis() - lastCheck < 150) return;
  lastCheck = millis();
  bool conn = bleConnected();
  if (!conn) { wasConnected = false; return; }
  StringPrint st;
  printStateJson(st);
  if (st.s != lastSent || !wasConnected) {
    // kurz warten nach dem Verbinden, bis das Handy Benachrichtigungen abonniert hat
    static uint32_t connectedAt = 0;
    if (!wasConnected) { wasConnected = true; connectedAt = millis(); lastSent = ""; return; }
    if (millis() - connectedAt < 1000) return;
    bleSend(st.s);
    lastSent = st.s;
  }
}

// ---------------------------------------------------------------- Setup / Loop
void setup() {
  Serial.begin(115200);
  delay(200);
  Serial.printf("\n=== Ambiente ESP32 – %s ===\n", FW_MARK);

  pinMode(IGNITION_PIN, IGNITION_ACTIVE_LOW ? INPUT_PULLUP : INPUT_PULLDOWN);
  pinMode(OTA_BUTTON_PIN, INPUT_PULLUP);

  stateBegin();      // öffnet NVS, wird auch für die LED-Anzahl gebraucht
  ledCountBegin();
  reverseBegin();
  fadeBegin();
  FastLED.addLeds<WS2812B, LED_PINS[0], GRB>(leds[0], gLedCount[0]);
  FastLED.addLeds<WS2812B, LED_PINS[1], GRB>(leds[1], gLedCount[1]);
  FastLED.addLeds<WS2812B, LED_PINS[2], GRB>(leds[2], gLedCount[2]);
  FastLED.addLeds<WS2812B, LED_PINS[3], GRB>(leds[3], gLedCount[3]);
  FastLED.setMaxPowerInVoltsAndMilliamps(5, MAX_MILLIAMPS);
  FastLED.clear(true);

  presetsBegin();
  fwInit();
  otaBegin();
  bleBegin();

  ignRaw = ignition = digitalRead(IGNITION_PIN) == (IGNITION_ACTIVE_LOW ? LOW : HIGH);
  setMode(ignition ? MODE_START : MODE_REST);
  if (ignition) bleOpenPairing();
  printHelp(Serial);
}

void loop() {
  static uint32_t lastFrame = 0;
  readSerial();
  serviceBle();
  bleLoop();
  fwLoop();
  readIgnition();
  readOtaButton();
  otaLoop();
  stateLoop();
  if (millis() - lastFrame >= FRAME_MS) {
    lastFrame = millis();
    render();
  }
}
