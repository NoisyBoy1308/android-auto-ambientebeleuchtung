#pragma once
#include <Arduino.h>

// Bluetooth Low Energy: textbasiertes Protokoll (siehe README, Abschnitt Bluetooth)
//  - RX (schreiben): eine Befehlszeile, gleiche Befehle wie seriell
//  - TX (Benachrichtigung): Antworten und Zustandsmeldungen, je Zeile ein JSON-Objekt, Zeilenende \n
void bleBegin();
bool bleConnected();
bool blePopCommand(String& line);   // nächste empfangene Befehlszeile (im loop abholen)
void bleSend(const String& text);   // Text senden, wird nach MTU aufgeteilt
void bleUnpairAll();
void bleLoop();                     // im loop aufrufen (Kopplungsfenster, abgelehnte Kopplungen trennen)
void bleOpenPairing();              // Kopplungsfenster öffnen (BLE_PAIR_WINDOW_MS, z. B. bei Zündung an)
bool blePairingOpen();
