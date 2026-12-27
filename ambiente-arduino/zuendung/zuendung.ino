// Ambiente – Zündungs-Steuerung (Arduino)
//
// Eingang:  ZUENDUNG_PIN  – Fahrbereitschaft (über Schaltstufe), LOW = Zündung an (INPUT_PULLUP)
// Ausgang:  POWER_PIN     – IRLZ44N, Stromversorgung ESP32: an bei Zündung, nach Zündung aus noch NACHLAUF_MS an
// Ausgang:  SIGNAL_PIN    – Zündsignal zum ESP32 über PC817: HIGH solange Zündung an (Dauersignal, kein Impuls);
//                           der Optokoppler zieht dann GPIO 22 des ESP32 auf Masse
//
// Ablauf:
//   Zündung an   -> POWER an, SIGNAL an  (ESP spielt Start-Animation)
//   Zündung aus  -> SIGNAL aus           (ESP spielt End-Animation, speichert Zustand)
//                -> nach NACHLAUF_MS POWER aus
//   Zündung wieder an während Nachlauf -> SIGNAL sofort wieder an, POWER bleibt an
//
// Kein delay(): Die Schleife reagiert jederzeit auf die Zündung.
// Absicherung gegen Hänger (z. B. nach Spannungseinbruch): Watchdog 8 s, Ausgänge werden ständig neu gesetzt.
// 8 s statt kürzer, weil der alte Nano-Bootloader nach einem Watchdog-Reset sonst in einer Reset-Schleife hängt.

#include <avr/wdt.h>

const uint8_t ZUENDUNG_PIN = 4;
const uint8_t SIGNAL_PIN   = 7;
const uint8_t POWER_PIN    = 6;

const unsigned long ENTPRELL_MS = 50;
const unsigned long NACHLAUF_MS = 3000;    // End-Animation (max. 2,5 s) + Speichern; so kurz wie möglich

bool zuendung = false;          // entprellter Zustand
bool rohLetzter = false;
unsigned long rohWechsel = 0;
unsigned long ausSeit = 0;
bool nachlauf = false;

void setup() {
  MCUSR = 0;
  wdt_disable();
  pinMode(ZUENDUNG_PIN, INPUT_PULLUP);
  pinMode(SIGNAL_PIN, OUTPUT);
  pinMode(POWER_PIN, OUTPUT);
  delay(5);                                   // Pull-up einschwingen lassen
  // Sofort den aktuellen Zustand übernehmen (wichtig nach einem Neustart bei laufender Zündung)
  zuendung = rohLetzter = digitalRead(ZUENDUNG_PIN) == LOW;
  digitalWrite(SIGNAL_PIN, zuendung);
  digitalWrite(POWER_PIN, zuendung);
  Serial.begin(115200);
  Serial.println(zuendung ? "Start: Zuendung AN" : "Start: Zuendung AUS");
  wdt_enable(WDTO_8S);
}

void loop() {
  wdt_reset();
  unsigned long jetzt = millis();
  bool roh = digitalRead(ZUENDUNG_PIN) == LOW;

  // Entprellen
  if (roh != rohLetzter) { rohLetzter = roh; rohWechsel = jetzt; }
  if (roh != zuendung && jetzt - rohWechsel >= ENTPRELL_MS) {
    zuendung = roh;
    if (zuendung) {
      digitalWrite(POWER_PIN, HIGH);
      digitalWrite(SIGNAL_PIN, HIGH);
      nachlauf = false;
    } else {
      digitalWrite(SIGNAL_PIN, LOW);
      ausSeit = jetzt;
      nachlauf = true;
    }
    Serial.println(zuendung ? "Zuendung AN" : "Zuendung AUS");
  }

  // Nachlauf: ESP-Versorgung verzögert abschalten
  if (nachlauf && jetzt - ausSeit >= NACHLAUF_MS) {
    nachlauf = false;
    Serial.println("Nachlauf vorbei, ESP aus");
  }

  // Ausgänge ständig auffrischen, damit eine Störung sie nicht dauerhaft verstellt
  digitalWrite(SIGNAL_PIN, zuendung);
  digitalWrite(POWER_PIN, zuendung || nachlauf);
}
