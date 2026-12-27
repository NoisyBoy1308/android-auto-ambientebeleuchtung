#pragma once
// Vorlage für die Zugangsdaten. Kopieren nach include/secrets.h und eigene Werte eintragen:
//   cp include/secrets.example.h include/secrets.h
// include/secrets.h wird von Git ignoriert. Diese Beispielwerte sind öffentlich – nicht so verwenden!

// Passwort des Update-Hotspots und für drahtlose Updates (mind. 8 Zeichen).
// Für "pio run -e auto-ota -t upload" dasselbe Passwort als Umgebungsvariable AMBIENTE_OTA_PASS setzen.
#define OTA_AP_PASS "bitte-aendern"

// 6-stellige Bluetooth-PIN, die das Handy beim ersten Koppeln abfragt.
#define BLE_PASSKEY 123456
