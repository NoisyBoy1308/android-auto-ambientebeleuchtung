# Ambiente ESP32 – Firmware Phase 1

## Testaufbau verdrahten (Standard-Pins, anpassbar in `include/config.h`)

| Funktion | GPIO |
| --- | --- |
| Kanal 1–4 (WS2812B Daten) | 26, 18, 19, 23 (wie im Auto) |
| Zündsignal vom Arduino (über PC817, Low = Zündung an) | 22 |
| BOOT-Taste 3 s halten | Hotspot für Update an |

LED-Masse und ESP-Masse verbinden. LEDs aus dem 5-V-Netzteil versorgen.

## Bauen und flashen

- Zuerst `include/secrets.example.h` nach `include/secrets.h` kopieren und eigene PIN und eigenes Hotspot-Passwort eintragen.
- Erstes Mal per USB: `pio run -e testbank -t upload`
- Danach drahtlos: mit WLAN **Ambiente-ESP32** (Passwort `OTA_AP_PASS` aus `include/secrets.h`) verbinden, dann
  `AMBIENTE_OTA_PASS=<Passwort> pio run -e testbank-ota -t upload` – oder im Browser `http://192.168.4.1` die `firmware.bin` hochladen.
- Seriell testen: `pio device monitor`, dann `help`.

## Testbefehle (seriell, 115200 Baud)

`status`, `presets`, `ign 1|0`, `preset <k> <id>`, `bri <k> <0-255>`, `power <k> 1|0`,
`rev <k> 1|0` (Richtung je Kanal), `start <typ> <ms>`, `end <typ> <ms>`, `ota` (Kanal 0 = alle).

## Firmware-Update per Bluetooth (aus der App)

- Version: `FW_VERSION` in `include/version.h`, bei jeder neuen Firmware erhöhen. Der ESP32 meldet sie im Zustand (`"fw"`), die App liest sie aus der mitgelieferten `firmware.bin` (Kennung `AMBIENTE_FW_VERSION=<n>;`).
- Ablauf:
  1. `fwbegin <bytes> <sha256-hex>` über RX → `{"t":"ok","cmd":"fwbegin"}`
  2. Daten an die Characteristic FW `8a1c0004-…` (Schreiben ohne Antwort): je Paket 4 Byte Offset (little endian) + bis zu 240 Byte.
     Der ESP32 bestätigt alle 4 KB und am Ende mit `{"t":"fw","rx":<bytes>}`. Bei einer Lücke meldet er `{"t":"fw","rx":<bytes>,"resync":1}`, die App sendet dann ab dort weiter. Die App hält höchstens 8 KB unbestätigt.
  3. `fwend` → SHA-256 prüfen, Firmware aktivieren, `{"t":"fw","done":1}`, 3× grün blinken, Neustart.
  - `fwabort` bricht ab. Fehler: `{"t":"fw","err":"…"}`, 3× rot blinken, die bisherige Firmware läuft weiter.
  - Abbruch auch bei getrennter Verbindung oder 15 s ohne Daten.
- Während der Übertragung atmen alle LEDs blau.

## Rollback

Neue Firmware wird erst nach 30 s fehlerfreier Laufzeit bestätigt. Startet sie vorher neu,
lädt der ESP32 automatisch die vorherige Version.

## Bluetooth (BLE)

- Gerätename `Ambiente`, beim ersten Koppeln die PIN `BLE_PASSKEY` aus `include/secrets.h`.
- Kopplungsfenster: Neue Handys lassen sich nur in den ersten 60 s nach Zündung an koppeln (`BLE_PAIR_WINDOW_MS`), nach 3 Fehlversuchen schließt es früher (`BLE_PAIR_MAX_FAILS`). Außerhalb des Fensters scheitert jede neue Kopplung. Über USB öffnet `pair` das Fenster von Hand.
- Dienst `8a1c0001-5b6e-4f43-9d2a-6d1f0a7e0001`
  - RX `8a1c0002-…` (schreiben): eine Befehlszeile, gleiche Befehle wie seriell (`help`).
  - TX `8a1c0003-…` (Benachrichtigung): Antworten als JSON, eine Zeile pro Objekt, Ende `\n`.
    Eine Zeile kann auf mehrere Benachrichtigungen verteilt sein – bis `\n` zusammensetzen.
- Antworten: `{"t":"ok","cmd":"bri"}`, `{"t":"err","cmd":…,"msg":…}`.
- Zustand kommt automatisch bei jeder Änderung (und 1 s nach dem Verbinden):
  `{"t":"state","mode":2,"ign":1,"sync":0,"ota":1,"ch":[{"on":1,"p":8,"bri":59,"n":5,"r":0},…],"start":{"a":1,"ms":2000},"end":{"a":1,"ms":2000}}`
  (mode: 0 Ruhe, 1 Start, 2 Betrieb, 3 Ende)
- `plist` liefert alle Presets, je Zeile `{"t":"preset","id":8,"name":"Standard","type":1,"speed":0,"rev":0,"soft":24,"own":0,"colors":["0000FF","FF0000"]}`, danach `{"t":"plist_end"}`.
- Eigene Presets: `pset <id 100-131> <typ> <speed> <rev> <soft> <RRGGBB,…> <Name>`, löschen mit `pdel <id>`.
  Typen: 0 Farbe, 1 Verlauf, 2 Atmen, 3 Komet, 4 Regenbogen.
- `unpair` vergisst alle gekoppelten Handys.
