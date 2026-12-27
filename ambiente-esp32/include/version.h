#pragma once
// Firmware-Version: bei jeder neuen Firmware um 1 erhöhen.
// Die App liest die Nummer aus der mitgelieferten firmware.bin (Kennung AMBIENTE_FW_VERSION=…)
// und vergleicht sie mit der Nummer, die der ESP32 im Zustand meldet ("fw").
#define FW_VERSION 4

#define FW_STR2(x) #x
#define FW_STR(x) FW_STR2(x)
