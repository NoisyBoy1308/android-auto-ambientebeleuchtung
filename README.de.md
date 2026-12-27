# Android-Auto-Ambientebeleuchtung

*English version: [README.md](README.md)*

Eigene Steuerung für eine nachgerüstete Ambientebeleuchtung mit 4 Kanälen WS2812B im Auto, bedienbar über eine Android-App und über **Android Auto** auf dem Fahrzeugdisplay. Sie ersetzt WLED durch eine eigene ESP32-Firmware, spricht mit dem Handy über Bluetooth Low Energy und läuft ohne Handy mit den zuletzt eingestellten Werten weiter.

Gebaut und getestet in einem Auto (Ford Explorer EV, 2026). Fahrzeugspezifisch sind nur Pinbelegung und LED-Anzahl, und beides ist einstellbar.

> **Bitte vor dem Nachbau oder Einbau in ein Fahrzeug den [Haftungsausschluss](#haftungsausschluss) lesen.**

## Funktionen

- 4 Kanäle: Preset, Helligkeit, an/aus und Richtung je Kanal oder alle Kanäle gemeinsam („Alle“)
- Effekte laufen auf dem ESP32: Einfarbig, Farbverlauf (stehend oder wandernd), Atmen, Komet, Regenbogen
- Wechsel von Preset, Farbe oder an/aus blendet 1 s weich über
- Eigene Presets in der App (bis zu 26), dazu 6 Farben und 6 Favoriten für Android Auto
- Start- und End-Animation bei Zündung an und aus
- Läuft ohne Handy: Der letzte Zustand wird im ESP32 gespeichert
- Android-Auto-Oberfläche aus den Vorlagen der Car App Library: Kanäle, Favoriten, Farben, Helligkeit ±5 %, an/aus
- Einstellungen lassen sich in der App auch offline ändern und werden beim nächsten Verbinden übertragen
- Firmware-Updates aus der App per Bluetooth (die App bringt die Firmware mit) oder über den eigenen WLAN-Hotspot des ESP32, mit automatischem Rollback; während des Updates atmen die LEDs blau, bei Erfolg blinken sie 3× grün

## Funktionsweise

```
Handy-App + Android Auto  ──BLE──►  ESP32 (Effekte, Presets, Zustand)  ──►  4 × WS2812B
                                         ▲
Zündung ──► Arduino Nano ────────────────┘  Zündsignal + schaltet ESP32 und LEDs ein/aus
```

- Der **Arduino Nano** liest die Zündung über einen PC817-Optokoppler, schaltet ESP32 und LED-Streifen mit einem IRLZ44N-MOSFET und gibt die Zündung über einen zweiten Optokoppler an den ESP32 weiter. 3 s nach Zündung aus schaltet er alles stromlos, damit nichts die 12-V-Batterie belastet.
- Der **ESP32** berechnet alle Effekte selbst. Das Handy schickt nur kurze Textbefehle und Preset-Beschreibungen.
- Die **App** enthält die Handy-Oberfläche und den Android-Auto-Teil (Kategorie IoT) in einem.

Architektur mit Diagrammen: [docs/ARCHITECTURE.de.md](docs/ARCHITECTURE.de.md)

## Aufbau des Repositorys

| Ordner | Inhalt |
| --- | --- |
| `ambiente-esp32/` | ESP32-Firmware (PlatformIO, Arduino-Framework, FastLED, NimBLE). Details und Bluetooth-Protokoll in der dortigen README |
| `ambiente-arduino/` | Sketch für den Arduino Nano: Zündung, Stromschaltung |
| `ambiente-app/` | Android-App (Kotlin, Jetpack Compose, Car App Library) |
| `docs/` | Architektur-Dokumentation (Deutsch und Englisch) |
| `ambiente-hardware/` | Schaltplan und Lochrasterplan der Testplatine (PDF), mit den Python-Skripten, die sie erzeugen; `rev2/`: gefertigte Platine (KiCad, Gerber, BOM/CPL für die Bestückung bei JLCPCB) |

## Hardware

| Teil | Hinweis |
| --- | --- |
| ESP32-WROOM-32-Board (z. B. D1 Mini ESP32) | muss Bluetooth haben – der ESP32-S2 hat keins |
| Arduino Nano (Klon genügt) | |
| 2 × Optokoppler PC817 | Zündung → Nano, Nano → ESP32 |
| MOSFET IRLZ44N (Logic-Level) | schaltet die Masse von ESP32 und LEDs |
| Step-down-Wandler LM2596 | 12 V → 5,0 V |
| Widerstände 2,2 kΩ, 1 kΩ, 100 Ω, 10 kΩ, 4 × 330 Ω | siehe Schaltplan |
| Elko 1000 µF / 10 V | empfohlen an den LED-Anschlüssen |
| WS2812B-Streifen, 4 Kanäle | Farbfolge GRB |

Standard-Pinbelegung (änderbar in `ambiente-esp32/include/config.h`):

| Signal | Pin |
| --- | --- |
| LED-Kanäle 1–4 | ESP32 GPIO 26, 18, 19, 23 |
| Zündung zum ESP32 (aktiv LOW, vom Optokoppler) | ESP32 GPIO 22 |
| Zündungseingang (aktiv LOW, vom Optokoppler) | Nano D4 |
| MOSFET-Gate | Nano D6 |
| Zündungsausgang zum Optokoppler | Nano D7 |

Schaltplan, Bauteilliste und Lochrasterplan: [`ambiente-hardware/Testplatine_Schaltplan.pdf`](ambiente-hardware/Testplatine_Schaltplan.pdf) und [`ambiente-hardware/Testplatine_Lochraster.pdf`](ambiente-hardware/Testplatine_Lochraster.pdf).

**Platine Rev2** (gefertigt, 69 × 80 mm, bestellt, noch nicht getestet): schaltet +5 V statt Masse, LM2596-Schaltregler auf der Platine, Verpol- und Überspannungsschutz, 1000 µF Puffer, Pegelwandler 74AHCT125 für die Datenleitungen, Sockel für Nano und ESP32, JST-SM-Kabel. Firmware und Nano-Sketch bleiben gleich. Siehe [`ambiente-hardware/rev2/README.md`](ambiente-hardware/rev2/README.md).

Der Strom ist in der Firmware begrenzt (`MAX_MILLIAMPS`, Standard 850 mA). Als 12-V-Quelle eignet sich eine, die nach dem Abschließen des Autos abschaltet, damit der Nano nicht dauerhaft läuft.

## Einrichtung

### 1. Firmware (ESP32)

Benötigt [PlatformIO](https://platformio.org/).

```sh
cd ambiente-esp32
cp include/secrets.example.h include/secrets.h   # eigene Bluetooth-PIN und eigenes Hotspot-Passwort eintragen
# Pins, LED-Anzahl und Strombegrenzung in include/config.h anpassen
pio run -e auto -t upload                        # erstes Flashen per USB
```

Spätere Updates drahtlos, auf zwei Wegen:

- **Aus der App per Bluetooth** (ab Firmware-Version 2 auf dem ESP32): Die App enthält die Firmware, mit der sie gebaut wurde. Einstellungen → Firmware → *Aktualisieren*. Dauert etwa 1–2 Minuten; Zündung anlassen. Die LEDs atmen blau, blinken bei Erfolg 3× grün (bei einem Fehler rot), danach startet der ESP32 neu. Bricht die Übertragung ab, läuft die bisherige Firmware weiter.
- **Über den Hotspot:** Hotspot einschalten (App → Einstellungen → Firmware-Update, oder BOOT-Taste 3 s halten), den Rechner mit dem WLAN `Ambiente-ESP32` verbinden, dann

```sh
AMBIENTE_OTA_PASS=<dein Hotspot-Passwort> pio run -e auto-ota -t upload
```

oder im Browser unter `http://192.168.4.1` die `firmware.bin` hochladen. Neue Firmware gilt nach 30 s ohne Absturz als bestätigt, sonst startet der ESP32 wieder die vorherige.

Bei jeder neuen Firmware `FW_VERSION` in `include/version.h` erhöhen; die App vergleicht sie mit der Version, die der ESP32 meldet.

### 2. Arduino Nano

```sh
cd ambiente-arduino
pio run -e nano -t upload      # alter Bootloader (die meisten Klone)
pio run -e nanonew -t upload   # neuer Bootloader
```

### 3. Android-App

Benötigt das Android-SDK (Android Studio oder Kommandozeilen-Tools) und JDK 17 oder neuer.

```sh
cd ambiente-app
./gradlew assembleDebug                         # liefert ../ambiente-esp32/.pio/build/auto/firmware.bin mit
./gradlew assembleDebug -PfirmwareEnv=testbank  # stattdessen die Firmware der Testplatine
```

Zuerst die Firmware bauen, damit die App die aktuelle Version mitbringt. Ohne Firmware-Build funktioniert die App, bietet aber kein Update per Bluetooth an.

Die APK liegt danach unter `app/build/outputs/apk/debug/app-debug.apk`. Beim ersten Start fragt die App nach der Berechtigung „Geräte in der Nähe“, findet den ESP32 und koppelt; Android fragt dabei die PIN aus `secrets.h` ab. Neue Handys lassen sich nur in der ersten Minute nach Zündung an koppeln (nach 3 Fehlversuchen schließt das Fenster früher); gekoppelte Handys verbinden sich jederzeit.

**Android Auto:** In den Android-Auto-Einstellungen auf dem Handy 10-mal auf die Version tippen (Entwicklermodus), dann in den Entwicklereinstellungen *Unbekannte Quellen* einschalten. Im echten Auto reicht das für Apps mit der Car App Library nicht: Android Auto zeigt sie nur, wenn Android sie als „aus dem Play Store installiert“ führt. Eine selbst gebaute App installierst du deshalb über den System-Installer mit Play Store als Quelle:

```sh
adb push app/build/outputs/apk/debug/app-debug.apk /sdcard/Download/ambiente.apk
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/ambiente.apk
adb shell content query --uri content://media/external/downloads --projection _id:_display_name --where "_display_name='ambiente.apk'"
# _id aus der Zeile oben einsetzen:
adb shell am start -a android.intent.action.VIEW -t application/vnd.android.package-archive \
  -d content://media/external/downloads/<_id> --grant-read-uri-permission \
  --es android.intent.extra.INSTALLER_PACKAGE_NAME com.android.vending
```

Auf dem Handy die Installation bestätigen. Prüfen mit `adb shell dumpsys package de.ambiente.licht`: Dort sollte `installerPackageName=com.android.vending` und `initiatingPackageName=com.google.android.packageinstaller` stehen. Das bei jedem Update wiederholen; nach einem normalen `adb install` verschwindet die App aus Android Auto. Google kann dieses Verhalten jederzeit ändern. In der Desktop Head Unit (DHU) gibt es diese Prüfung nicht, dort erscheint die App immer.

### 4. An das eigene Auto anpassen

- Kanalnamen: App → Einstellungen (Zahnrad)
- LED-Anzahl je Kanal: App → Einstellungen oder `LED_COUNT` in `config.h`
- Umgekehrte Laufrichtung eines Streifens: in der App unter Einstellungen → Richtung je Kanal (Standard: `LED_REVERSE` in `config.h`)

## Haftungsausschluss

Dies ist ein privates Hobbyprojekt, veröffentlicht in der Hoffnung, dass es nützlich ist. **Nachbau und Nutzung erfolgen vollständig auf eigene Gefahr.**

- Software, Dokumentation, Schaltpläne und Pläne werden ohne jede Gewährleistung bereitgestellt („wie besehen“). Der Autor übernimmt **keinerlei Haftung** für Schäden jeder Art, insbesondere an Fahrzeugen, Batterien, Elektronik oder sonstigem Eigentum, für Verletzungen, Datenverlust, Bußgelder oder andere Folgen, die aus Nachbau, Einbau oder Nutzung dieses Projekts entstehen.
- Eingriffe in die Fahrzeugelektrik können Kurzschlüsse, Brände, eine entladene oder beschädigte Batterie und Fehlfunktionen von Fahrzeugsystemen verursachen. Sie können die Herstellergarantie, die Betriebserlaubnis oder den Versicherungsschutz beeinträchtigen. Nur mit entsprechenden Kenntnissen durchführen und im Zweifel von einer Fachkraft prüfen lassen.
- Die Innenbeleuchtung darf den Fahrer weder blenden noch ablenken. Die geltenden Vorschriften (in Deutschland u. a. die StVZO) liegen in deiner Verantwortung. App und Android-Auto-Oberfläche nur bedienen, wenn es die Verkehrslage zulässt.
- Schaltplan und Lochrasterplan beschreiben eine Testplatine und wurden nicht für den Einsatz im Fahrzeug geprüft.
- Dieses Projekt steht in keiner Verbindung zu Ford Motor Company, Google LLC oder anderen Herstellern und wird von ihnen weder unterstützt noch gesponsert. Ford, Android und Android Auto sind Marken ihrer jeweiligen Inhaber und werden nur zur Beschreibung der Kompatibilität genannt.

## Lizenz

[MIT](LICENSE) © 2026 NoisyBoy1308. Rechtlich maßgeblich ist der englische Lizenztext.
