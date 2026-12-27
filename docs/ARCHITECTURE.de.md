# Architektur

*English version: [ARCHITECTURE.md](ARCHITECTURE.md)*

Dieses Dokument beschreibt, wie die Teile des Projekts zusammenspielen: Hardware, Arduino Nano, ESP32-Firmware, Android-App und Android Auto. Bauen und Installieren steht in der [README](../README.de.md).

## 1. Systemüberblick

```mermaid
flowchart LR
    subgraph Phone["Android-Handy"]
        UI["Handy-Oberfläche<br/>(Jetpack Compose)"]
        AA["Android-Auto-Teil<br/>(Car App Library, IoT)"]
        Repo["AmbienteRepo<br/>(gemeinsamer Zustand,<br/>Offline-Warteschlange)"]
        UI --> Repo
        AA --> Repo
    end
    HU["Fahrzeugdisplay<br/>(Android Auto, kabellos)"]
    subgraph Car["Steuerplatine im Auto"]
        Nano["Arduino Nano<br/>Zündung + Strom"]
        ESP["ESP32<br/>Effekte, Presets, Zustand"]
        Nano -- "Zündsignal<br/>(PC817)" --> ESP
    end
    LEDs["4 × WS2812B<br/>Fußraum, Türen,<br/>Dashboard, Mittelkonsole"]
    IGN["Zündung / Fahrbereitschaft"] --> Nano
    AA <-. "Projektion über WLAN" .-> HU
    Repo <-- "Bluetooth LE<br/>Textprotokoll" --> ESP
    ESP --> LEDs
```

Grundsätze:

- **Der ESP32 macht die Arbeit.** Er berechnet jedes Bild selbst und speichert Presets und den letzten Zustand. Das Handy schickt nur kurze Befehle. Dadurch bleiben Effekte flüssig, und das Licht funktioniert ohne Handy.
- **Bluetooth LE statt WLAN.** Bei kabellosem Android Auto ist das WLAN des Handys mit dem Auto belegt. BLE läuft parallel.
- **Kein Ruhestrom.** Der Nano schaltet ESP32 und LEDs 3 s nach Zündung aus stromlos.

## 2. Hardware und Stromversorgung

```mermaid
flowchart TB
    F52["12 V geschaltet<br/>(Sicherung F52, aus ~15 min<br/>nach dem Abschließen)"] --> Buck["LM2596<br/>12 V → 5 V"]
    IGN["Zündsignal 12 V<br/>(Testplatine: Schalter S1)"] --> R1["R1 2,2 kΩ"]
    R1 --> U1["PC817 U1"]
    U1 -- "D4, LOW = an" --> Nano["Arduino Nano"]
    Buck -- "+5 V, immer" --> Nano
    Buck -- "+5 V" --> ESP["ESP32"]
    Buck -- "+5 V" --> LED["LED-Streifen"]
    Nano -- "D6 → R3 100 Ω" --> Q1["IRLZ44N Q1<br/>schaltet GND_SW"]
    Nano -- "D7 → R2 1 kΩ" --> U2["PC817 U2"]
    U2 -- "GPIO 22, LOW = an" --> ESP
    ESP -- "GPIO 26/18/19/23<br/>über 330 Ω" --> LED
    ESP -. "GND_SW" .-> Q1
    LED -. "GND_SW" .-> Q1
    Q1 --> GND["GND"]
```

- ESP32 und LEDs hängen dauerhaft an +5 V. Q1 schaltet ihre **Masse** (`GND_SW`). GND und GND_SW dürfen nie direkt verbunden werden; die einzige Verbindung zwischen Nano-Seite und ESP32 ist der Optokoppler U2.
- Die Firmware begrenzt den LED-Strom über FastLED auf `MAX_MILLIAMPS` (Standard 850 mA).
- Vollständiger Schaltplan: [`ambiente-hardware/Testplatine_Schaltplan.pdf`](../ambiente-hardware/Testplatine_Schaltplan.pdf).

## 3. Ablauf bei Zündung an und aus

Der Nano-Sketch (`ambiente-arduino/zuendung/zuendung.ino`) entprellt die Zündung (50 ms), steuert zwei Ausgänge und hat einen Watchdog mit 8 s. Er setzt seine Ausgänge bei jedem Schleifendurchlauf neu, damit eine Störung sie nicht dauerhaft verstellt.

```mermaid
sequenceDiagram
    participant I as Zündung
    participant N as Arduino Nano
    participant Q as Q1 (Strom)
    participant E as ESP32
    participant L as LEDs

    I->>N: an (D4 LOW)
    N->>Q: D6 HIGH → Strom an
    N->>E: D7 HIGH → GPIO 22 LOW
    E->>E: Start, Zustand und Presets laden
    E->>L: Start-Animation (z. B. 2 s Aufblenden)
    E->>L: letztes Preset je Kanal

    I->>N: aus (D4 HIGH)
    N->>E: D7 LOW → GPIO 22 HIGH
    E->>E: Zustand sofort speichern
    E->>L: End-Animation (max. 2,5 s)
    Note over N: Nachlauf 3 s
    N->>Q: D6 LOW → ESP32 und LEDs aus

    opt Zündung im Nachlauf wieder an
        I->>N: an
        N->>E: D7 sofort HIGH
        E->>L: erneut Start-Animation
    end
```

## 4. ESP32-Firmware

### Module

```mermaid
flowchart TB
    main["main.cpp<br/>setup/loop, Modi, Rendern,<br/>Befehlsverarbeitung"]
    state["state.cpp<br/>LightState, LED-Anzahl<br/>(NVS 'ambiente')"]
    presets["presets.cpp<br/>eigene Presets 100–131<br/>(NVS 'presets')"]
    effects["effects.cpp<br/>eingebaute Presets 0–8,<br/>renderPreset, applyTransition"]
    ble["ble.cpp<br/>NimBLE, Kopplung mit PIN,<br/>Empfangspuffer, Aufteilen"]
    ota["ota.cpp<br/>Hotspot, ArduinoOTA,<br/>HTTP-Upload, Rollback"]
    fwu["fwupdate.cpp<br/>Update per Bluetooth,<br/>SHA-256, LED-Signale"]
    cfg["config.h / secrets.h<br/>Pins, Grenzen, PIN, Passwort"]
    fastled[("FastLED")]
    nimble[("NimBLE-Arduino")]

    main --> state & presets & effects & ble & ota & fwu
    ble --> fwu
    presets --> effects
    effects --> fastled
    main --> fastled
    ble --> nimble
    cfg -.-> main & ble & ota
```

Die Hauptschleife kommt ohne blockierende Aufrufe aus:

```mermaid
flowchart LR
    A[readSerial] --> B[serviceBle] --> C[readIgnition] --> D[readOtaButton] --> E[otaLoop] --> F[stateLoop] --> G{"20 ms vorbei?"}
    G -- ja --> H[render] --> A
    G -- nein --> A
```

Befehle von der seriellen Schnittstelle und von BLE laufen durch dieselbe Auswertung. So lässt sich jeder Befehl auch über USB testen.

### Betriebsmodi

```mermaid
stateDiagram-v2
    [*] --> Ruhe: Start, Zündung aus
    [*] --> Start: Start, Zündung an
    Ruhe --> Start: Zündung an
    Start --> Betrieb: Start-Animation fertig
    Start --> Ende: Zündung aus
    Betrieb --> Ende: Zündung aus (Zustand gespeichert)
    Ende --> Start: Zündung an
    Ende --> Ruhe: End-Animation fertig
    Ruhe: Ruhe – LEDs dunkel
    Start: Start – Einblenden (Typ, Dauer)
    Betrieb: Betrieb – Presets
    Ende: Ende – Ausblenden (≤ 2,5 s)
```

Während ein Firmware-Upload läuft, bleiben die LEDs dunkel.

### Ein Bild berechnen

```mermaid
flowchart LR
    P["Kanal<br/>Preset + an/aus"] --> R["renderPreset<br/>Effekt, Farben, Tempo"]
    R --> B["Helligkeit<br/>immer je Kanal"]
    B --> F["Überblendung 1 s<br/>bei Wechsel von Preset oder an/aus"]
    F --> T{"Start oder Ende?"}
    T -- ja --> TR["applyTransition<br/>Blende / Wischen /<br/>Mitte / Ränder"]
    T -- nein --> REV
    TR --> REV["Richtung umkehren<br/>(je Kanal, rev)"]
    REV --> S["FastLED.show<br/>Strombegrenzung"]
```

- **Alle** (Kanal 0) setzt Preset, an/aus oder Helligkeit jedes Kanals; ein Sync-Overlay gibt es seit Firmware 3 nicht mehr.
- **Richtung** lässt sich je Kanal umkehren (`rev`, eigener NVS-Eintrag `rev`), zusätzlich zur Richtung im Preset.
- **Effekt-Typen:** Einfarbig, Farbverlauf (stehend oder wandernd, Übergang einstellbar), Atmen, Komet, Regenbogen.
- **Presets:** 0–8 eingebaut (8 = Standard-Verlauf Blau → Rot), 100–125 eigene Presets, 126–131 die sechs Android-Auto-Farben. Jedes Preset hat bis zu 4 Farben, Tempo, Richtung und Übergangsbreite.

### Dauerhafte Speicherung (NVS)

| Bereich / Schlüssel | Inhalt | Geschrieben |
| --- | --- | --- |
| `ambiente` / `state` | `LightState`: je Kanal an/Preset/Helligkeit, Start- und End-Animation | 5 s nach der letzten Änderung, sofort bei Zündung aus |
| `ambiente` / `leds` | LED-Anzahl je Kanal | sofort bei `leds` |
| `presets` / `p<id>` | ein eigenes Preset (id 100–131) | bei `pset`, gelöscht bei `pdel` |

Das verzögerte Speichern schont den Flash, wenn die Helligkeit mehrmals hintereinander geändert wird.

### Firmware-Update und Rollback

Zwei Wege führen zum gleichen Ergebnis: Die neue Firmware landet in der inaktiven OTA-Partition und muss sich nach dem Neustart bewähren.

```mermaid
flowchart TB
    subgraph BLE["Aus der App per Bluetooth"]
        A1["App bringt firmware.bin mit<br/>(Version aus AMBIENTE_FW_VERSION)"] --> A2["fwbegin Größe sha256"]
        A2 --> A3["Daten an FW-Characteristic<br/>Offset + 240 Byte, 8-KB-Fenster"]
        A3 --> A4["fwend: SHA-256 prüfen"]
    end
    subgraph WIFI["Über den Hotspot"]
        B0["Hotspot an<br/>(BLE 'ota', BOOT-Taste 3 s)"] --> B1["ArduinoOTA oder<br/>HTTP POST /update"]
    end
    A4 --> D["in inaktive<br/>OTA-Partition schreiben"]
    B1 --> D
    D --> E["Neustart mit neuer Firmware"]
    E --> F{"30 s ohne<br/>Absturz?"}
    F -- ja --> G["als gültig markieren"]
    F -- "nein (Neustart)" --> H["Bootloader nimmt wieder<br/>die vorherige Firmware"]
    B0 -. "10 min ohne Verbindung" .-> I["Hotspot aus"]
```

```mermaid
sequenceDiagram
    participant A as App
    participant E as ESP32
    participant L as LEDs

    A->>E: fwbegin 1132880 <sha256>
    E-->>A: ok
    E->>L: blau atmen
    loop bis alle Bytes bestätigt
        A->>E: Pakete (Offset + Daten), max. 8 KB unbestätigt
        E-->>A: {"t":"fw","rx":n} alle 4 KB
        opt Lücke (Puffer war voll)
            E-->>A: {"t":"fw","rx":n,"resync":1}
            A->>E: ab n erneut senden
        end
    end
    A->>E: fwend
    alt Prüfsumme stimmt
        E-->>A: {"t":"fw","done":1}
        E->>L: 3× grün blinken
        E->>E: Neustart mit neuer Firmware
    else Fehler / Verbindung weg / 15 s ohne Daten
        E-->>A: {"t":"fw","err":"…"}
        E->>L: 3× rot blinken, bisherige Firmware läuft weiter
    end
```

Hotspot-Passwort und OTA-Passwort sind gleich (`OTA_AP_PASS` in `secrets.h`).

## 5. Bluetooth-Protokoll

- Gerätename `Ambiente`, ein GATT-Dienst `8a1c0001-5b6e-4f43-9d2a-6d1f0a7e0001`
  - RX `…0002` (schreiben): eine Befehlszeile
  - TX `…0003` (Benachrichtigung): ein JSON-Objekt pro Zeile, Ende `\n`, in MTU-große Stücke aufgeteilt
  - FW `…0004` (schreiben ohne Antwort): Firmware-Daten beim Update per Bluetooth
- Kopplung mit 6-stelliger PIN (`BLE_PASSKEY`); ungekoppelte Geräte können weder lesen noch schreiben.
- **Kopplungsfenster:** Neue Geräte können sich nur in den ersten 60 s nach Zündung an koppeln (`BLE_PAIR_WINDOW_MS`); nach 3 Fehlversuchen schließt das Fenster früher (`BLE_PAIR_MAX_FAILS`). Außerhalb des Fensters beantwortet der ESP32 eine Kopplungsanfrage mit einer Zufalls-PIN, sodass sie scheitert, und trennt die Verbindung. Gekoppelte Geräte verbinden sich jederzeit. Über USB öffnet `pair` das Fenster von Hand.
- Groß- und Kleinschreibung der Befehle ist egal. Die vollständige Liste steht in [`ambiente-esp32/README.md`](../ambiente-esp32/README.md).

```mermaid
sequenceDiagram
    participant A as App (BleClient)
    participant E as ESP32

    A->>E: nach Dienst-UUID suchen, verbinden
    A->>E: MTU 247 anfordern
    alt noch nicht gekoppelt
        A->>E: createBond
        E-->>A: PIN-Abfrage → Nutzer gibt PIN ein
    end
    A->>E: Benachrichtigungen auf TX einschalten
    E-->>A: {"t":"state",...} (1 s nach dem Verbinden)
    A->>E: plist
    E-->>A: {"t":"preset",...} × n
    E-->>A: {"t":"plist_end"}
    A->>E: preset 2 5
    E-->>A: {"t":"ok","cmd":"preset"}
    E-->>A: {"t":"state",...} (nach jeder Änderung)
```

## 6. Android-App

### Aufbau

```mermaid
flowchart TB
    subgraph Handy-Oberfläche
        MA["MainActivity"] --> UI["Ui.kt<br/>Reiter Live / Presets /<br/>Animation / Auto, Einstellungen"]
        UI --> ED["Editor.kt<br/>Preset-Editor, Farbwähler"]
        UI --> VM["AmbienteViewModel"]
    end
    subgraph Android Auto
        CS["AmbienteCarService"] --> HS["HomeScreen"]
        HS --> CH["ChannelScreen"] --> CO["ColorScreen"]
    end
    VM --> R["AmbienteRepo<br/>(Singleton)"]
    HS & CH & CO --> R
    R --> BC["BleClient<br/>Suche, Kopplung, GATT,<br/>Neuverbindung"]
    R --> SP[("SharedPreferences<br/>Cache, Warteschlange, Favoriten,<br/>Farben, Kanalnamen")]
    R --> M["Model.kt<br/>LightState, Preset,<br/>Protocol (lesen/schreiben)"]
    BC <-- BLE --> ESP["ESP32"]
```

- `AmbienteRepo` ist die einzige Datenquelle für Handy-Oberfläche und Android Auto. Beide beobachten dieselben Kotlin-Flows (Zustand, Presets, Verbindung, ausstehende Änderungen). Eine Änderung im Auto erscheint deshalb sofort auf dem Handy und umgekehrt.
- `BleClient` verbindet sich selbstständig und baut die Verbindung nach einem Abbruch neu auf.

```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> SCANNING: Start / neuer Versuch
    SCANNING --> CONNECTING: Gerät gefunden
    SCANNING --> IDLE: 15 s ohne Treffer, später erneut
    CONNECTING --> PAIRING: nicht gekoppelt
    CONNECTING --> READY: gekoppelt, Benachrichtigungen an
    PAIRING --> READY: PIN eingegeben
    READY --> IDLE: Verbindung verloren
    CONNECTING --> IDLE: Fehler
```

### Offline-Änderungen

Einstellungen (Presets, Start- und End-Animation, LED-Anzahl) lassen sich ohne Verbindung ändern. Die Live-Steuerung (aktuelles Preset, Helligkeit, an/aus) braucht eine Verbindung, damit beim Einsteigen nie überraschend ein alter Zustand gesetzt wird.

```mermaid
sequenceDiagram
    participant U as Nutzer
    participant R as AmbienteRepo
    participant P as SharedPreferences
    participant E as ESP32

    Note over R,P: Preset-Liste und Zustand werden bei jeder Verbindung zwischengespeichert
    U->>R: Preset 101 bearbeiten (offline)
    R->>P: vormerken "p101" → pset-Befehl
    R-->>U: Liste zeigt Änderung, Hinweis "1 ausstehend"
    U->>R: End-Animation ändern (offline)
    R->>P: vormerken "end" (ersetzt älteres "end")
    Note over R,E: später: Verbindung READY
    R->>E: alle vorgemerkten Befehle senden
    R->>E: plist + state
    E-->>R: aktuelle Liste und Zustand
    R->>P: Warteschlange leeren
    R-->>U: "2 Offline-Änderung(en) übertragen"
```

Die Warteschlange behält pro Schlüssel nur den letzten Befehl (`p<id>`, `start`, `end`, `leds<k>`, `rev<k>`). Bricht die Verbindung vor der Bestätigung ab, bleibt sie erhalten und wird beim nächsten Mal erneut gesendet. Wird ein offline angelegtes Preset wieder gelöscht, verschwindet es nur aus der Warteschlange.

### Android-Auto-Bildschirme

```mermaid
flowchart LR
    H["HomeScreen<br/>Liste: 4 Zonen (Farbkreis,<br/>Preset, Helligkeit), Alle"] -- "Kanal / Alle" --> C["ChannelScreen<br/>Titel: Name · ☀ %<br/>Kopfzeile: − / +<br/>Raster: 6 Favoriten<br/>runde Tasten: Farben, an/aus"]
    C -- Farben --> K["ColorScreen<br/>6 Farben"]
    K -- "Tipp: Farbe setzen, bleibt offen" --> K
```

- Nur aus Vorlagen der Car App Library gebaut (`ListTemplate` für die Startseite, `GridTemplate` für Kanäle und Farben). Anordnung und Kachelgröße bestimmt das Autoradio.
- Zwei Ebenen für die häufigen Aktionen, drei für Farben; Android Auto erlaubt bis zu fünf.
- Die Helligkeit ändert sich pro Tipp um 5 %, weil ein Schieberegler während der Fahrt nicht erlaubt ist.
- Favoriten, die sechs Farben und die Kanalnamen werden in der Handy-App gewählt. Die Farben liegen als Presets 126–131 auf dem ESP32 und werden bei jeder Verbindung abgeglichen.

## 7. Konfiguration im Überblick

| Was | Wo |
| --- | --- |
| Pins, Standardwerte für LED-Anzahl und Laufrichtung, Strombegrenzung, Zeiten (auch Überblendung `FADE_MS`), Kopplungsfenster | `ambiente-esp32/include/config.h` |
| Bluetooth-PIN, Hotspot-/OTA-Passwort | `ambiente-esp32/include/secrets.h` (nicht in Git, Vorlage `secrets.example.h`) |
| Nachlaufzeit, Entprellung | `ambiente-arduino/zuendung/zuendung.ino` |
| LED-Anzahl und Richtung je Kanal im Betrieb | App → Einstellungen (gespeichert auf dem ESP32) |
| Kanalnamen, Favoriten, Android-Auto-Farben | App (gespeichert auf dem Handy; Farben zusätzlich auf dem ESP32) |
