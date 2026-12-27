# Architecture

*Deutsche Fassung: [ARCHITECTURE.de.md](ARCHITECTURE.de.md)*

This document describes how the parts of the project fit together: hardware, Arduino Nano, ESP32 firmware, Android app and Android Auto. For building and installing, see the [README](../README.md).

## 1. System overview

```mermaid
flowchart LR
    subgraph Phone["Android phone"]
        UI["Phone UI<br/>(Jetpack Compose)"]
        AA["Android Auto part<br/>(Car App Library, IoT)"]
        Repo["AmbienteRepo<br/>(shared state, offline queue)"]
        UI --> Repo
        AA --> Repo
    end
    HU["Car display<br/>(Android Auto, wireless)"]
    subgraph Car["Control board in the car"]
        Nano["Arduino Nano<br/>ignition + power"]
        ESP["ESP32<br/>effects, presets, state"]
        Nano -- "ignition signal<br/>(PC817)" --> ESP
    end
    LEDs["4 × WS2812B<br/>footwell, doors,<br/>dashboard, console"]
    IGN["Ignition / ready-to-drive"] --> Nano
    AA <-. "projection over Wi-Fi" .-> HU
    Repo <-- "Bluetooth LE<br/>text protocol" --> ESP
    ESP --> LEDs
```

Design principles:

- **The ESP32 does the work.** It renders every frame itself and stores presets and the last state. The phone only sends short commands, so effects stay smooth and the lighting works without a phone.
- **Bluetooth LE instead of Wi-Fi.** With wireless Android Auto the phone's Wi-Fi is taken by the car. BLE runs in parallel.
- **No standby consumption.** The Nano cuts power to the ESP32 and the LEDs 3 s after the ignition is switched off.

## 2. Hardware and power

```mermaid
flowchart TB
    F52["12 V switched supply<br/>(fuse F52, off ~15 min after locking)"] --> Buck["LM2596<br/>12 V → 5 V"]
    IGN["Ignition signal 12 V<br/>(test board: switch S1)"] --> R1["R1 2.2 kΩ"]
    R1 --> U1["PC817 U1"]
    U1 -- "D4, LOW = on" --> Nano["Arduino Nano"]
    Buck -- "+5 V, always" --> Nano
    Buck -- "+5 V" --> ESP["ESP32"]
    Buck -- "+5 V" --> LED["LED strips"]
    Nano -- "D6 → R3 100 Ω" --> Q1["IRLZ44N Q1<br/>switches GND_SW"]
    Nano -- "D7 → R2 1 kΩ" --> U2["PC817 U2"]
    U2 -- "GPIO 22, LOW = on" --> ESP
    ESP -- "GPIO 26/18/19/23<br/>via 330 Ω" --> LED
    ESP -. "GND_SW" .-> Q1
    LED -. "GND_SW" .-> Q1
    Q1 --> GND["GND"]
```

- ESP32 and LEDs are permanently on +5 V. Q1 switches their **ground** (`GND_SW`). GND and GND_SW must never be connected directly; the only link between the Nano side and the ESP32 is optocoupler U2.
- The firmware limits the LED current to `MAX_MILLIAMPS` (850 mA by default) via FastLED.
- Full schematic: [`ambiente-hardware/Testplatine_Schaltplan.pdf`](../ambiente-hardware/Testplatine_Schaltplan.pdf).

## 3. Ignition sequence

The Nano sketch (`ambiente-arduino/zuendung/zuendung.ino`) debounces the ignition (50 ms), drives two outputs and has an 8 s watchdog. It refreshes its outputs on every loop pass so that a glitch cannot leave them in a wrong state.

```mermaid
sequenceDiagram
    participant I as Ignition
    participant N as Arduino Nano
    participant Q as Q1 (power)
    participant E as ESP32
    participant L as LEDs

    I->>N: on (D4 LOW)
    N->>Q: D6 HIGH → power on
    N->>E: D7 HIGH → GPIO 22 LOW
    E->>E: boot, load state and presets
    E->>L: start animation (e.g. 2 s fade-in)
    E->>L: last preset per channel

    I->>N: off (D4 HIGH)
    N->>E: D7 LOW → GPIO 22 HIGH
    E->>E: save state immediately
    E->>L: end animation (max. 2.5 s)
    Note over N: run-on 3 s
    N->>Q: D6 LOW → ESP32 and LEDs off

    opt Ignition back on during run-on
        I->>N: on
        N->>E: D7 HIGH immediately
        E->>L: start animation again
    end
```

## 4. ESP32 firmware

### Modules

```mermaid
flowchart TB
    main["main.cpp<br/>setup/loop, modes, render,<br/>command parser"]
    state["state.cpp<br/>LightState, LED counts<br/>(NVS 'ambiente')"]
    presets["presets.cpp<br/>user presets 100–131<br/>(NVS 'presets')"]
    effects["effects.cpp<br/>built-in presets 0–8,<br/>renderPreset, applyTransition"]
    ble["ble.cpp<br/>NimBLE, passkey pairing,<br/>RX queue, TX chunking"]
    ota["ota.cpp<br/>hotspot, ArduinoOTA,<br/>HTTP upload, rollback"]
    fwu["fwupdate.cpp<br/>update over Bluetooth,<br/>SHA-256, LED signals"]
    cfg["config.h / secrets.h<br/>pins, limits, PIN, password"]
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

The main loop runs without blocking calls:

```mermaid
flowchart LR
    A[readSerial] --> B[serviceBle] --> C[readIgnition] --> D[readOtaButton] --> E[otaLoop] --> F[stateLoop] --> G{"20 ms elapsed?"}
    G -- yes --> H[render] --> A
    G -- no --> A
```

Commands from the serial port and from BLE go through the same parser, so every command can be tested over USB.

### Operating modes

```mermaid
stateDiagram-v2
    [*] --> Rest: boot, ignition off
    [*] --> Start: boot, ignition on
    Rest --> Start: ignition on
    Start --> Run: start animation finished
    Start --> End: ignition off
    Run --> End: ignition off (state saved)
    End --> Start: ignition on
    End --> Rest: end animation finished
    Rest: Rest – LEDs dark
    Start: Start – fade in (start type, ms)
    Run: Run – presets
    End: End – fade out (≤ 2.5 s)
```

While a firmware upload is running, the LEDs stay dark.

### Rendering one frame

```mermaid
flowchart LR
    P["channel<br/>preset + on/off"] --> R["renderPreset<br/>effect, colours, speed"]
    R --> B["brightness<br/>always per channel"]
    B --> F["cross-fade 1 s<br/>when preset or on/off changes"]
    F --> T{"Start or End?"}
    T -- yes --> TR["applyTransition<br/>fade / wipe / center / edges"]
    T -- no --> REV
    TR --> REV["reverse direction<br/>(per channel, rev)"]
    REV --> S["FastLED.show<br/>current limit"]
```

- **All** (channel 0) sets preset, on/off or brightness of every channel; the sync overlay was removed in firmware 3.
- **Direction** can be reversed per channel (`rev`, own NVS key `rev`), on top of the preset's direction.
- **Effect types:** solid, gradient (static or moving, adjustable softness), breathe, comet, rainbow.
- **Presets:** 0–8 built in (8 = default gradient blue → red), 100–125 user presets, 126–131 the six Android Auto colours. Each preset holds up to 4 colours, speed, direction and softness.

### Persistent storage (NVS)

| Namespace / key | Content | Written |
| --- | --- | --- |
| `ambiente` / `state` | `LightState`: per channel on/preset/brightness, start and end animation | 5 s after the last change, immediately at ignition off |
| `ambiente` / `leds` | LED count per channel | immediately on `leds` |
| `presets` / `p<id>` | one user preset (id 100–131) | on `pset`, removed on `pdel` |

Debounced saving keeps flash wear low when brightness is changed repeatedly.

### Firmware update and rollback

Two ways lead to the same result: the new firmware is written to the inactive OTA partition and must prove itself after the restart.

```mermaid
flowchart TB
    subgraph BLE["From the app over Bluetooth"]
        A1["app bundles firmware.bin<br/>(version from AMBIENTE_FW_VERSION)"] --> A2["fwbegin size sha256"]
        A2 --> A3["data to FW characteristic<br/>offset + 240 bytes, 8 KB window"]
        A3 --> A4["fwend: check SHA-256"]
    end
    subgraph WIFI["Over the hotspot"]
        B0["hotspot on<br/>(BLE 'ota', BOOT button 3 s)"] --> B1["ArduinoOTA or<br/>HTTP POST /update"]
    end
    A4 --> D["write to inactive<br/>OTA partition"]
    B1 --> D
    D --> E["reboot into new firmware"]
    E --> F{"runs 30 s<br/>without crash?"}
    F -- yes --> G["mark valid"]
    F -- "no (reset)" --> H["bootloader rolls back<br/>to previous firmware"]
    B0 -. "10 min without client" .-> I["hotspot off"]
```

```mermaid
sequenceDiagram
    participant A as App
    participant E as ESP32
    participant L as LEDs

    A->>E: fwbegin 1132880 <sha256>
    E-->>A: ok
    E->>L: breathe blue
    loop until all bytes confirmed
        A->>E: chunks (offset + data), max. 8 KB unconfirmed
        E-->>A: {"t":"fw","rx":n} every 4 KB
        opt gap (buffer was full)
            E-->>A: {"t":"fw","rx":n,"resync":1}
            A->>E: resend from n
        end
    end
    A->>E: fwend
    alt checksum ok
        E-->>A: {"t":"fw","done":1}
        E->>L: blink green 3×
        E->>E: restart into new firmware
    else error / connection lost / 15 s without data
        E-->>A: {"t":"fw","err":"…"}
        E->>L: blink red 3×, previous firmware keeps running
    end
```

The hotspot password and the OTA password are the same (`OTA_AP_PASS` in `secrets.h`).

## 5. Bluetooth protocol

- Device name `Ambiente`, one GATT service `8a1c0001-5b6e-4f43-9d2a-6d1f0a7e0001`
  - RX `…0002` (write): one command line
  - TX `…0003` (notify): one JSON object per line, terminated by `\n`, split into MTU-sized chunks
  - FW `…0004` (write without response): firmware data during a Bluetooth update
- Pairing with a 6-digit passkey (`BLE_PASSKEY`); unpaired devices cannot read or write.
- **Pairing window:** new devices can only pair during the first 60 s after the ignition is switched on (`BLE_PAIR_WINDOW_MS`); 3 failed attempts close it early (`BLE_PAIR_MAX_FAILS`). Outside the window the ESP32 answers a pairing request with a random passkey, so it fails, and drops the connection. Bonded devices reconnect at any time. Over USB, `pair` opens the window manually.
- Commands are case-insensitive. The full list is in [`ambiente-esp32/README.md`](../ambiente-esp32/README.md).

```mermaid
sequenceDiagram
    participant A as App (BleClient)
    participant E as ESP32

    A->>E: scan for service UUID, connect
    A->>E: request MTU 247
    alt not bonded yet
        A->>E: createBond
        E-->>A: passkey request → user enters PIN
    end
    A->>E: enable notifications on TX
    E-->>A: {"t":"state",...} (1 s after connect)
    A->>E: plist
    E-->>A: {"t":"preset",...} × n
    E-->>A: {"t":"plist_end"}
    A->>E: preset 2 5
    E-->>A: {"t":"ok","cmd":"preset"}
    E-->>A: {"t":"state",...} (after every change)
```

## 6. Android app

### Structure

```mermaid
flowchart TB
    subgraph Phone UI
        MA["MainActivity"] --> UI["Ui.kt<br/>tabs Live / Presets /<br/>Animation / Auto, settings"]
        UI --> ED["Editor.kt<br/>preset editor, colour picker"]
        UI --> VM["AmbienteViewModel"]
    end
    subgraph Android Auto
        CS["AmbienteCarService"] --> HS["HomeScreen"]
        HS --> CH["ChannelScreen"] --> CO["ColorScreen"]
    end
    VM --> R["AmbienteRepo<br/>(singleton)"]
    HS & CH & CO --> R
    R --> BC["BleClient<br/>scan, bond, GATT,<br/>reconnect"]
    R --> SP[("SharedPreferences<br/>cache, queue, favourites,<br/>colours, channel names")]
    R --> M["Model.kt<br/>LightState, Preset,<br/>Protocol (parse/format)"]
    BC <-- BLE --> ESP["ESP32"]
```

- `AmbienteRepo` is the single source of truth for phone UI and Android Auto. Both observe the same Kotlin flows (state, presets, connection, pending changes), so a change in the car shows up on the phone immediately and vice versa.
- `BleClient` connects automatically and reconnects after a drop.

```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> SCANNING: start / retry
    SCANNING --> CONNECTING: device found
    SCANNING --> IDLE: 15 s timeout, retry later
    CONNECTING --> PAIRING: not bonded
    CONNECTING --> READY: bonded, notifications on
    PAIRING --> READY: PIN entered
    READY --> IDLE: connection lost
    CONNECTING --> IDLE: error
```

### Offline changes

Settings (presets, start/end animation, LED counts) can be changed without a connection. Live control (current preset, brightness, on/off) needs a connection, so that an old state is never applied by surprise when getting into the car.

```mermaid
sequenceDiagram
    participant U as User
    participant R as AmbienteRepo
    participant P as SharedPreferences
    participant E as ESP32

    Note over R,P: last preset list and state cached on every connect
    U->>R: edit preset 101 (offline)
    R->>P: queue "p101" → pset command
    R-->>U: list shows change, banner "1 pending"
    U->>R: change end animation (offline)
    R->>P: queue "end" (replaces older "end")
    Note over R,E: later: connection READY
    R->>E: send all queued commands
    R->>E: plist + state
    E-->>R: current list and state
    R->>P: clear queue
    R-->>U: "2 offline change(s) transferred"
```

The queue keeps only the latest command per key (`p<id>`, `start`, `end`, `leds<k>`, `rev<k>`). If the connection drops before confirmation, the queue stays and is sent again next time. Deleting a preset that was created offline only removes it from the queue.

### Android Auto screens

```mermaid
flowchart LR
    H["HomeScreen<br/>list: 4 zones (colour circle,<br/>preset, brightness), All"] -- "channel / All" --> C["ChannelScreen<br/>title: name · ☀ %<br/>header: − / +<br/>grid: 6 favourites<br/>FAB: colours, on/off"]
    C -- colours --> K["ColorScreen<br/>6 colours"]
    K -- "tap: set colour, stays open" --> K
```

- Built only from Car App Library templates (`ListTemplate` for the home screen, `GridTemplate` for channels and colours). Layout and tile size are decided by the car's head unit.
- Two levels for the common actions, three for colours; Android Auto allows up to five.
- Brightness changes in steps of 5 % per tap, as a slider is not allowed while driving.
- Favourites, the six colours and the channel names are chosen in the phone app. The colours are stored on the ESP32 as presets 126–131 and synchronised on every connection.

## 7. Configuration overview

| What | Where |
| --- | --- |
| Pins, default LED counts and direction, current limit, timings (incl. cross-fade `FADE_MS`), pairing window | `ambiente-esp32/include/config.h` |
| BLE PIN, hotspot/OTA password | `ambiente-esp32/include/secrets.h` (not in Git, template `secrets.example.h`) |
| Run-on time, debounce | `ambiente-arduino/zuendung/zuendung.ino` |
| LED count and direction per channel at runtime | app → settings (stored on the ESP32) |
| Channel names, favourites, Android Auto colours | app (stored on the phone; colours also on the ESP32) |
