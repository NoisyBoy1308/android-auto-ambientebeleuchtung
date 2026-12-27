# Platine Rev2

Gefertigte Platine für den Einbau im Auto. Sie ersetzt die Lochraster-Testplatine (Rev1).
Maße 69 × 80 mm, 2 Lagen, 4 Befestigungslöcher M3.

## Änderungen gegenüber Rev1

| Rev1 | Rev2 |
|---|---|
| LM2596-Modul, Masse der LEDs und des ESP32 geschaltet (IRLZ44N) | LM2596S-5.0 direkt auf der Platine, über seinen ON/OFF-Eingang abgeschaltet. Alle Massen gemeinsam |
| Optokoppler zwischen Nano und ESP32 | 2N7002, zieht GPIO22 auf Masse (gleiche Logik, Firmware unverändert) |
| Kein Schutz am Eingang | PTC-Sicherung 1,5 A, Verpolschutzdiode SS34, TVS-Diode SMBJ20A, 100 µF + 1 µF |
| Kein Pufferkondensator für die LEDs | 1000 µF am 5-V-Ausgang, 100 nF an den LED-Anschlüssen |
| LED-Daten mit 3,3 V | Pegelwandler 74AHCT125 auf 5 V, 330 Ω je Ausgang |
| Nano am Buck-Ausgang | Eigener 78L05 für den Nano (Dauer-5 V) |
| Dupont- und Lötverbindungen | Kabel mit JST-SM direkt eingelötet, Kabelbinder als Zugentlastung |

Nano-Sketch und ESP32-Firmware bleiben unverändert.

## Dateien

| Datei | Inhalt |
|---|---|
| `Platine_Rev2_Gerber.zip` | Gerber- und Bohrdaten für die Fertigung |
| `bom.csv` | Stückliste im JLCPCB-Format (mit LCSC-Nummern) |
| `cpl.csv` | Bestückungsliste (Positionen und Drehung) im JLCPCB-Format |
| `Platine_Rev2.pdf` | Seite 1 Schaltplan, Seite 2 Ober­seite und Bestückungsplan |
| `quellen/` | KiCad-Platine und die Python-Skripte, die sie erzeugen (KiCad 7, Freerouting 2.1) |

## Bestellen bei JLCPCB

1. Auf jlcpcb.com „Order now“ und `Platine_Rev2_Gerber.zip` hochladen.
2. Einstellungen: 2 Lagen, 1,6 mm, HASL bleifrei, 1 oz Kupfer. Die übrigen Werte bleiben auf Standard.
3. „PCB Assembly“ einschalten: Seite **Top**, Anzahl z. B. 2 von 5. „Confirm“.
4. `bom.csv` und `cpl.csv` hochladen. Alle 19 Positionen müssen ein Bauteil zugeordnet haben.
5. **In der Platzierungsvorschau jedes Bauteil prüfen**, vor allem die Lage von Pin 1 und Polarität:
   - U1 PC817, U2 LM2596, U3 74AHCT125, U4 78L05, Q1/Q2: Pin-1-Markierung passend zum Aufdruck.
   - C1/C3 (Elkos): Pluspol zur „+“-Markierung.
   - D1–D4: Kathodenstrich zum Strich im Aufdruck.
   Falsch gedrehte Bauteile in der Vorschau korrigieren.
6. Bestellen. 9 Bauteile sind „Extended Parts“ (je etwa 3 $ Rüstkosten einmal pro Bestellung).

## Selbst löten

- Buchsenleisten: A1/A2 2 × 15 Pole für den Nano, A3/A4 2 × 10 Pole für den ESP32 D1 Mini (nur die inneren Reihen). USB zeigt jeweils zum unteren Rand.
- J1 Eingang: 1 = +12 V Dauerplus (eckiges Pad), 2 = GND, 3 = Zündung.
- J2–J5 LED-Kanäle 1–4: 1 = +5 V (eckiges Pad), 2 = DIN, 3 = GND.
- Kabel von oben einlöten und mit einem Kabelbinder durch die zwei Löcher daneben sichern.
- Vor dem ersten Einschalten: Ohne Nano und ESP32 12 V anlegen, an der Nano-Buchse 5 V prüfen (Pin 5V gegen GND). Der Schaltregler ist ohne Nano aus.

Hinweis: Platine und Fertigungsdaten sind nicht in einer echten Fertigung erprobt. Nutzung auf eigene Gefahr, siehe Haftungsausschluss im Haupt-README.
