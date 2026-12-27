#include "ota.h"
#include "config.h"
#include <WiFi.h>
#include <ArduinoOTA.h>
#include <WebServer.h>
#include <Update.h>
#include <esp_ota_ops.h>

// Arduino-Core: Bestätigung der neuen Firmware selbst übernehmen (Rollback)
extern "C" bool verifyRollbackLater() { return true; }

static bool apOn = false;
static bool uploading = false;
static bool pendingVerify = false;
static uint32_t lastActivity = 0;
static WebServer server(80);

static void markValidIfPending() {
  if (pendingVerify && millis() > OTA_VALIDATE_AFTER_MS) {
    esp_ota_mark_app_valid_cancel_rollback();
    pendingVerify = false;
    Serial.println("[ota] neue Firmware als gueltig markiert");
  }
}

static void handleRoot() {
  lastActivity = millis();
  const esp_partition_t* p = esp_ota_get_running_partition();
  String s = "<html><body><h3>Ambiente ESP32</h3><p>Partition: ";
  s += p ? p->label : "?";
  s += "</p><form method='POST' action='/update' enctype='multipart/form-data'>"
       "<input type='file' name='firmware'><input type='submit' value='Update'></form></body></html>";
  server.send(200, "text/html", s);
}

static void handleUpdateDone() {
  bool ok = !Update.hasError();
  server.send(ok ? 200 : 500, "text/plain", ok ? "OK, Neustart" : "Fehler");
  if (ok) {
    delay(500);
    ESP.restart();
  }
  uploading = false;
}

static void handleUpload() {
  HTTPUpload& up = server.upload();
  lastActivity = millis();
  if (up.status == UPLOAD_FILE_START) {
    uploading = true;
    Serial.printf("[ota] HTTP-Upload: %s\n", up.filename.c_str());
    if (!Update.begin(UPDATE_SIZE_UNKNOWN)) Update.printError(Serial);
  } else if (up.status == UPLOAD_FILE_WRITE) {
    if (Update.write(up.buf, up.currentSize) != up.currentSize) Update.printError(Serial);
  } else if (up.status == UPLOAD_FILE_END) {
    if (Update.end(true)) Serial.printf("[ota] %u Bytes geschrieben\n", up.totalSize);
    else Update.printError(Serial);
  } else if (up.status == UPLOAD_FILE_ABORTED) {
    Update.abort();
    uploading = false;
  }
}

void otaEnable() {
  lastActivity = millis();
  if (apOn) return;
  WiFi.mode(WIFI_AP);
  WiFi.softAP(OTA_AP_SSID, OTA_AP_PASS);
  ArduinoOTA.setHostname("ambiente-esp32");
  ArduinoOTA.setPassword(OTA_AP_PASS);
  ArduinoOTA
    .onStart([]() { uploading = true; Serial.println("[ota] Upload startet"); })
    .onEnd([]() { Serial.println("[ota] fertig, Neustart"); })
    .onProgress([](unsigned int done, unsigned int total) { lastActivity = millis(); })
    .onError([](ota_error_t e) { uploading = false; Serial.printf("[ota] Fehler %u\n", e); });
  ArduinoOTA.begin();
  server.on("/", HTTP_GET, handleRoot);
  server.on("/update", HTTP_POST, handleUpdateDone, handleUpload);
  server.begin();
  apOn = true;
  Serial.printf("[ota] Hotspot \"%s\" an, IP %s\n", OTA_AP_SSID, WiFi.softAPIP().toString().c_str());
}

static void otaDisable() {
  server.stop();
  ArduinoOTA.end();
  WiFi.softAPdisconnect(true);
  WiFi.mode(WIFI_OFF);
  apOn = false;
  Serial.println("[ota] Hotspot aus");
}

void otaBegin() {
  esp_ota_img_states_t st;
  const esp_partition_t* running = esp_ota_get_running_partition();
  if (esp_ota_get_state_partition(running, &st) == ESP_OK && st == ESP_OTA_IMG_PENDING_VERIFY) {
    pendingVerify = true;
    Serial.println("[ota] neue Firmware – wird nach 30 s bestaetigt");
  }
#if OTA_ALWAYS_ON
  otaEnable();
#else
  WiFi.mode(WIFI_OFF);
#endif
}

void otaLoop() {
  markValidIfPending();
  if (!apOn) return;
  ArduinoOTA.handle();
  server.handleClient();
#if !OTA_ALWAYS_ON
  if (!uploading && WiFi.softAPgetStationNum() > 0) lastActivity = millis();
  if (!uploading && millis() - lastActivity > OTA_TIMEOUT_MS) otaDisable();
#endif
}

bool otaActive() { return apOn; }
bool otaInProgress() { return uploading; }
