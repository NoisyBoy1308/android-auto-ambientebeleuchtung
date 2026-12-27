# Android Auto ambient lighting

*Deutsche Fassung: [README.de.md](README.de.md)*

Custom control for a 4-channel WS2812B ambient lighting retrofit in a car, operated from an Android app and from **Android Auto** on the car's display. It replaces a WLED setup with purpose-built ESP32 firmware, talks to the phone over Bluetooth Low Energy, and keeps running with the last settings when no phone is around.

Built for and tested in one car (Ford Explorer EV, 2026), but nothing in it is specific to that model except the pin assignment and LED counts, which are configurable.

> **Please read the [disclaimer](#disclaimer) before building or installing anything in a vehicle.**

## Features

- 4 independent LED channels: preset, brightness, on/off and direction per channel, or all channels at once
- Effects run on the ESP32: solid colour, gradient (static or moving), breathing, comet, rainbow
- Changing a preset, colour or on/off cross-fades smoothly over 1 s
- Own presets created in the app (up to 26), plus 6 colours and 6 favourites for Android Auto
- Start and end animation when the ignition is switched on and off
- Works without a phone: the last state is stored on the ESP32
- Android Auto screen built from the Car App Library templates: channels, favourites, colours, brightness ±5 %, on/off
- Settings can be changed in the app while offline and are sent on the next connection
- Firmware updates from the app over Bluetooth (the app bundles the firmware), or over the ESP32's own Wi-Fi hotspot, with automatic rollback; the LEDs breathe blue during the update and blink green three times on success

## How it works

```
Phone app + Android Auto  ──BLE──►  ESP32 (effects, presets, state)  ──►  4 × WS2812B
                                         ▲
Ignition ──► Arduino Nano ───────────────┘  ignition signal + switches ESP32 and LEDs on/off
```

- The **Arduino Nano** reads the ignition (via a PC817 optocoupler), switches the ESP32 and the LED strips with an IRLZ44N MOSFET and passes the ignition state to the ESP32 through a second optocoupler. 3 s after the ignition is switched off it cuts power completely, so nothing drains the 12 V battery.
- The **ESP32** renders all effects itself. The phone only sends short text commands and preset definitions.
- The **app** is one Android app containing both the phone UI and the Android Auto part (category IoT).

Architecture with diagrams: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)

## Repository layout

| Folder | Contents |
| --- | --- |
| `ambiente-esp32/` | ESP32 firmware (PlatformIO, Arduino framework, FastLED, NimBLE). Details and BLE protocol in its README |
| `ambiente-arduino/` | Arduino Nano sketch: ignition handling, power switching |
| `ambiente-app/` | Android app (Kotlin, Jetpack Compose, Car App Library) |
| `docs/` | Architecture documentation (English and German) |
| `ambiente-hardware/` | Schematic and stripboard layout of the test board (PDF, German), with the Python scripts that generate them; `rev2/`: manufactured PCB (KiCad, Gerber, BOM/CPL for JLCPCB assembly) |

## Hardware

| Part | Notes |
| --- | --- |
| ESP32-WROOM-32 board (e.g. D1 Mini ESP32) | must have Bluetooth – the ESP32-S2 does not |
| Arduino Nano (clone is fine) | |
| 2 × PC817 optocoupler | ignition → Nano, Nano → ESP32 |
| IRLZ44N logic-level MOSFET | switches ground of ESP32 and LEDs |
| LM2596 buck converter | 12 V → 5.0 V |
| Resistors 2.2 kΩ, 1 kΩ, 100 Ω, 10 kΩ, 4 × 330 Ω | see schematic |
| 1000 µF / 10 V electrolytic capacitor | recommended at the LED connectors |
| WS2812B strips, 4 channels | GRB order |

Default wiring (change in `ambiente-esp32/include/config.h`):

| Signal | Pin |
| --- | --- |
| LED channels 1–4 | ESP32 GPIO 26, 18, 19, 23 |
| Ignition to ESP32 (active low, from optocoupler) | ESP32 GPIO 22 |
| Ignition input (active low, from optocoupler) | Nano D4 |
| MOSFET gate | Nano D6 |
| Ignition output to optocoupler | Nano D7 |

Full schematic, parts list and stripboard plan: [`ambiente-hardware/Testplatine_Schaltplan.pdf`](ambiente-hardware/Testplatine_Schaltplan.pdf) and [`ambiente-hardware/Testplatine_Lochraster.pdf`](ambiente-hardware/Testplatine_Lochraster.pdf).

**Board Rev2** (manufactured PCB, 69 × 80 mm, ordered, not yet tested): switches +5 V instead of ground, on-board LM2596 buck converter, reverse-polarity and surge protection, 1000 µF buffer, 74AHCT125 level shifter for the data lines, sockets for Nano and ESP32, JST-SM pigtails. Firmware and Nano sketch are unchanged. See [`ambiente-hardware/rev2/README.md`](ambiente-hardware/rev2/README.md).

The power budget is limited in firmware (`MAX_MILLIAMPS`, default 850 mA). Choose a 12 V source that switches off after the car is locked, so the Nano does not run permanently.

## Setup

### 1. Firmware (ESP32)

Requires [PlatformIO](https://platformio.org/).

```sh
cd ambiente-esp32
cp include/secrets.example.h include/secrets.h   # set your own BLE PIN and hotspot password
# adjust pins, LED counts and current limit in include/config.h
pio run -e auto -t upload                        # first flash over USB
```

Later updates over the air, two ways:

- **From the app over Bluetooth** (firmware version 2 or newer on the ESP32): the app contains the firmware it was built with. Settings → Firmware → *Update*. Takes about 1–2 minutes; keep the ignition on. The LEDs breathe blue, blink green three times on success (red on failure), then the ESP32 restarts. If the transfer is interrupted, the previous firmware keeps running.
- **Over the hotspot:** switch the hotspot on (app → settings → firmware update, or hold the BOOT button for 3 s), connect your computer to the Wi-Fi `Ambiente-ESP32`, then

```sh
AMBIENTE_OTA_PASS=<your hotspot password> pio run -e auto-ota -t upload
```

or upload `firmware.bin` in the browser at `http://192.168.4.1`. A new firmware is confirmed after 30 s without a crash; otherwise the ESP32 rolls back to the previous one.

For each new firmware, increase `FW_VERSION` in `include/version.h`; the app compares it with the version the ESP32 reports.

### 2. Arduino Nano

```sh
cd ambiente-arduino
pio run -e nano -t upload      # old bootloader (most clones)
pio run -e nanonew -t upload   # new bootloader
```

### 3. Android app

Requires the Android SDK (Android Studio or command-line tools) and JDK 17+.

```sh
cd ambiente-app
./gradlew assembleDebug                         # bundles ../ambiente-esp32/.pio/build/auto/firmware.bin
./gradlew assembleDebug -PfirmwareEnv=testbank  # bundle the test board firmware instead
```

Build the firmware first, so the app ships the current version. Without a firmware build the app works, but offers no Bluetooth update.

The APK ends up in `app/build/outputs/apk/debug/app-debug.apk`. On first start the app asks for the "Nearby devices" permission, finds the ESP32 and pairs; Android asks for the PIN from `secrets.h`. New phones can only pair within the first minute after the ignition is switched on (3 failed attempts close the window early); paired phones connect at any time.

**Android Auto:** in the Android Auto settings on the phone, tap the version 10 times to enable developer mode, then enable *Unknown sources* in the developer settings. In a real car this is not enough for apps built with the Car App Library: Android Auto only shows them if the package is registered as installed by the Play Store. For a self-built app, install it through the system installer with the Play Store as installer:

```sh
adb push app/build/outputs/apk/debug/app-debug.apk /sdcard/Download/ambiente.apk
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/ambiente.apk
adb shell content query --uri content://media/external/downloads --projection _id:_display_name --where "_display_name='ambiente.apk'"
# use the _id from the line above:
adb shell am start -a android.intent.action.VIEW -t application/vnd.android.package-archive \
  -d content://media/external/downloads/<_id> --grant-read-uri-permission \
  --es android.intent.extra.INSTALLER_PACKAGE_NAME com.android.vending
```

Confirm the installation on the phone. Check with `adb shell dumpsys package de.ambiente.licht`: it should show `installerPackageName=com.android.vending` and `initiatingPackageName=com.google.android.packageinstaller`. Repeat this for every update; a plain `adb install` makes the app disappear from Android Auto. This behaviour of Android Auto may change at any time. The Desktop Head Unit (DHU) does not perform this check, so the app always shows up there.

### 4. Adapt to your car

- Channel names: app → settings (gear icon)
- LED count per channel: app → settings, or `LED_COUNT` in `config.h`
- Reversed strip direction: in the app under Settings → Direction per channel (default: `LED_REVERSE` in `config.h`)

## Disclaimer

This is a private hobby project, published in the hope that it is useful. **Use it entirely at your own risk.**

- The software and all documentation, schematics and plans are provided "as is", without warranty of any kind. The author accepts **no liability** for damage of any kind, including damage to vehicles, batteries, electronics or other property, injuries, data loss, fines or other consequences resulting from building, installing or using this project.
- Work on a vehicle's electrical system can cause short circuits, fire, a drained or damaged battery and malfunctions of vehicle systems. It may void the vehicle's warranty or affect its type approval or insurance cover. Only do it if you have the necessary knowledge, and have it checked by a qualified person if in doubt.
- Interior lighting must not dazzle or distract the driver. Check the regulations that apply where you drive. Only operate the app and the Android Auto screen when it is safe to do so.
- The schematics and the stripboard layout describe a test board; they have not been reviewed for automotive use.
- This project is not affiliated with, endorsed by or sponsored by Ford Motor Company, Google LLC or any other manufacturer. Ford, Android and Android Auto are trademarks of their respective owners and are used only to describe compatibility.

## License

[MIT](LICENSE) © 2026 NoisyBoy1308
