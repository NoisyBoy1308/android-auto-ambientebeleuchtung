#include "effects.h"

const Preset BUILTIN_PRESETS[] = {
  // id, name,          type,        n, farben,                                                   speed, reverse, softness
  {8, "Standard",       FX_GRADIENT, 2, {CRGB(0, 0, 255), CRGB(255, 0, 0)},                         0, 0, 24},  // WLED "Default": Blau -> kurz Violett -> Rot
  {0, "Weiss warm",     FX_SOLID,    1, {CRGB(255, 160, 70)},                                       0, 0},
  {1, "Blau",           FX_SOLID,    1, {CRGB(0, 60, 255)},                                         0, 0},
  {2, "Rot",            FX_SOLID,    1, {CRGB(255, 0, 0)},                                          0, 0},
  {3, "Ozean",          FX_GRADIENT, 3, {CRGB(0, 30, 255), CRGB(0, 200, 180), CRGB(0, 30, 255)},   40, 0},
  {4, "Sonnenuntergang",FX_GRADIENT, 3, {CRGB(255, 40, 0), CRGB(255, 0, 80), CRGB(120, 0, 255)},   0, 0},
  {5, "Atmen Lila",     FX_BREATHE,  1, {CRGB(160, 0, 255)},                                        60, 0},
  {6, "Komet Cyan",     FX_COMET,    1, {CRGB(0, 255, 255)},                                       120, 0},
  {7, "Regenbogen",     FX_RAINBOW,  0, {},                                                         50, 0},
};
const uint8_t BUILTIN_PRESET_COUNT = sizeof(BUILTIN_PRESETS) / sizeof(BUILTIN_PRESETS[0]);


// Farbe an Position pos (0..65535) aus bis zu 4 Stützfarben, zyklisch bei wrap
static CRGB gradientAt(const Preset& p, uint16_t pos) {
  uint8_t n = p.ncolors < 1 ? 1 : (p.ncolors > 4 ? 4 : p.ncolors);
  if (n == 1) return p.colors[0];
  uint32_t scaled = (uint32_t)pos * (n - 1);          // 0 .. (n-1)*65535
  uint8_t seg = scaled >> 16;
  uint8_t frac = (scaled >> 8) & 0xFF;
  if (seg >= n - 1) return p.colors[n - 1];
  if (p.softness && p.softness < 255) {   // Übergang auf die Mitte des Abschnitts verkürzen
    int16_t f = ((int16_t)frac - 128) * 255 / p.softness + 128;
    frac = f < 0 ? 0 : (f > 255 ? 255 : f);
  }
  return blend(p.colors[seg], p.colors[seg + 1], frac);
}

void renderPreset(const Preset& p, uint32_t nowMs, CRGB* leds, uint16_t n) {
  if (n == 0) return;
  // Phase läuft je nach speed; 255 ≈ 1 Umlauf pro Sekunde
  uint32_t phase = (nowMs * p.speed) / 4;   // 0..~65535 pro Sekunde bei speed 255
  if (p.reverse) phase = 0u - phase;

  switch (p.type) {
    case FX_SOLID:
      fill_solid(leds, n, p.colors[0]);
      break;

    case FX_GRADIENT:
      for (uint16_t i = 0; i < n; i++) {
        uint16_t pos = (uint32_t)i * 65535u / (n > 1 ? n - 1 : 1);
        if (p.speed) {
          // wandernd: Verlauf hin und zurück spiegeln, damit es keine Kante gibt
          uint16_t t = pos + (uint16_t)phase;
          pos = (t < 32768) ? t * 2 : (65535 - t) * 2;
        }
        leds[i] = gradientAt(p, pos);
      }
      break;

    case FX_BREATHE: {
      uint8_t b = sin8((uint8_t)(phase >> 8));
      b = scale8(b, 230) + 25;   // nie ganz aus
      CRGB c = p.colors[0];
      c.nscale8_video(b);
      fill_solid(leds, n, c);
      break;
    }

    case FX_COMET: {
      fadeToBlackBy(leds, n, 255);
      uint16_t head = ((uint32_t)(uint16_t)phase * n) >> 16;
      uint16_t tail = n / 4 + 2;
      for (uint16_t k = 0; k < tail; k++) {
        int32_t idx = (int32_t)head - k;
        if (idx < 0) idx += n;
        CRGB c = p.colors[0];
        c.nscale8_video(255 - (k * 255 / tail));
        leds[idx] = c;
      }
      break;
    }

    case FX_RAINBOW:
      fill_rainbow(leds, n, (uint8_t)(phase >> 8), max(1, 256 / max<int>(1, n)));
      break;

    default:
      fill_solid(leds, n, CRGB::Black);
  }
}

void applyTransition(uint8_t type, uint8_t progress, CRGB* leds, uint16_t n) {
  if (progress == 255 || type == TR_NONE || n == 0) {
    if (type == TR_NONE && progress < 255) fill_solid(leds, n, CRGB::Black);
    return;
  }
  switch (type) {
    case TR_FADE:
      for (uint16_t i = 0; i < n; i++) leds[i].nscale8_video(progress);
      break;

    case TR_WIPE: {
      uint32_t lit = (uint32_t)n * progress / 255;
      for (uint16_t i = lit; i < n; i++) leds[i] = CRGB::Black;
      break;
    }

    case TR_CENTER: {   // sichtbarer Bereich wächst aus der Mitte
      float half = n / 2.0f;
      float r = half * progress / 255.0f;
      for (uint16_t i = 0; i < n; i++) {
        float d = fabsf((i + 0.5f) - half);
        if (d > r) leds[i] = CRGB::Black;
      }
      break;
    }

    case TR_EDGES: {    // sichtbarer Bereich wächst von beiden Enden
      float half = n / 2.0f;
      float r = half * progress / 255.0f;
      for (uint16_t i = 0; i < n; i++) {
        float fromEdge = min((float)i + 0.5f, (float)n - i - 0.5f);
        if (fromEdge > r) leds[i] = CRGB::Black;
      }
      break;
    }
  }
}

const char* transitionName(uint8_t type) {
  switch (type) {
    case TR_NONE: return "keine";
    case TR_FADE: return "Blende";
    case TR_WIPE: return "Wischen";
    case TR_CENTER: return "Mitte";
    case TR_EDGES: return "Raender";
  }
  return "?";
}
