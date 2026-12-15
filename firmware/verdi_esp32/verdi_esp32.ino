#include <WiFi.h>
#include <WebServer.h>
#include <WiFiClientSecure.h>
#include <HTTPClient.h>
#include <time.h>
#include <ESPmDNS.h>
#include <Preferences.h>
#include <ArduinoJson.h>
#include <DHT.h>
#include <Wire.h>
#include <Adafruit_GFX.h>
#include <Adafruit_SSD1306.h>
#include "mbedtls/md.h"
#include "secrets.h"

#define PIN_DHT     4
#define PIN_SOIL_DO 16
#define PIN_SOIL_AO 34

#define SOIL_DIGITAL 1
#define SOIL_DO_DRY_LEVEL HIGH
#define PIN_BUZZER       17
#define PIN_LED_AMARILLO 18
#define PIN_LED_ROJO     19
#define PIN_LED_VERDE    23

#define TEMP_MIN 10.0f
#define TEMP_MAX 30.0f
#define BLINK_MS 300UL

#define SOIL_RAW_DRY 3200
#define SOIL_RAW_WET 1300

#define DEVICE_ID   "verdi-esp32-01"
#define DEVICE_NAME "Verdi-ESP32"
#define MAX_PUMP_S  30
#define COOLDOWN_MS 60000UL
#define READ_MS      2000UL

struct Riego { uint32_t id; char modo[8]; uint16_t durS; uint8_t antes; uint8_t despues; uint32_t finMs; uint32_t epoch; };
Riego ring[10];
uint8_t ringCount = 0, ringHead = 0;

Preferences prefs;
WebServer server(80);
WebServer webDiag(8080);
DHT dht(PIN_DHT, DHT11);
Adafruit_SSD1306 oled(128, 64, &Wire, -1);
bool oledOk = false;

int umbral = 35, duracion = 8;
bool alarma = true, modoAuto = true;
uint32_t riegoSeq = 0;
uint64_t lastNonce = 0;

int soilPct = 0, soilRaw = 0;
float temp = 0, hAire = 0;
bool sensorOk = true;

bool pumpOn = false;
unsigned long pumpEnd = 0, lastRead = 0, lastCooldown = 0, lastOled = 0;
uint8_t pumpStartPct = 0;
char pumpMode[8] = "auto";
uint16_t pumpDur = 0;
bool hadCooldown = false;

#define CLOUD_STATE_MS   10000UL
#define CLOUD_CMD_MS     5000UL
#define CLOUD_READING_MS 60000UL
#define CMD_MAX_AGE_S    300
WiFiClientSecure secureClient;
HTTPClient cloudHttp;
String idToken;
bool haveToken = false, cloudOk = false;
unsigned long tokenAt = 0, lastCloudState = 0, lastCloudCmd = 0, lastCloudReading = 0, cloudRetryAt = 0;
uint8_t cloudFails = 0;
uint32_t riegoSubido = 0;

bool tempOk() { return temp >= TEMP_MIN && temp <= TEMP_MAX; }

void updateLeds() {
  unsigned long now = millis();
  bool seca = sensorOk && soilPct < umbral;
  bool buena = sensorOk && soilPct >= umbral && tempOk();
  if (!sensorOk) {
    digitalWrite(PIN_LED_ROJO, (now / 150UL) % 2 == 0);
    digitalWrite(PIN_LED_VERDE, LOW);
  } else {
    digitalWrite(PIN_LED_ROJO, seca);
    digitalWrite(PIN_LED_VERDE, buena);
  }
  digitalWrite(PIN_LED_AMARILLO, pumpOn && (now / BLINK_MS) % 2 == 0);
}

void ledTest() {
  const int pins[3] = {PIN_LED_ROJO, PIN_LED_AMARILLO, PIN_LED_VERDE};
  for (int i = 0; i < 3; i++) { digitalWrite(pins[i], HIGH); delay(250); digitalWrite(pins[i], LOW); }
}

void beep(int ms) { if (alarma) { tone(PIN_BUZZER, 2000, ms); } }

void loadConfig() {
  prefs.begin("verdi", false);
  umbral = prefs.getInt("umbral", 35);
  duracion = prefs.getInt("dur", 8);
  alarma = prefs.getBool("alarma", true);
  modoAuto = prefs.getBool("auto", true);
  riegoSeq = prefs.getUInt("seq", 0);
  lastNonce = prefs.getULong64("nonce", 0);
  riegoSubido = prefs.getUInt("subido", 0);
}

void saveConfig() {
  prefs.putInt("umbral", umbral);
  prefs.putInt("dur", duracion);
  prefs.putBool("alarma", alarma);
  prefs.putBool("auto", modoAuto);
}

void readSensors() {
#if SOIL_DIGITAL

  int dryVotes = 0;
  for (int i = 0; i < 5; i++) { if (digitalRead(PIN_SOIL_DO) == SOIL_DO_DRY_LEVEL) dryVotes++; delay(2); }
  bool seca = dryVotes >= 3;
  soilRaw = seca ? 1 : 0;
  sensorOk = true;
  soilPct = seca ? 0 : 100;
#else
  long sum = 0;
  for (int i = 0; i < 8; i++) { sum += analogRead(PIN_SOIL_AO); delay(2); }
  soilRaw = sum / 8;
  sensorOk = soilRaw > 100 && soilRaw < 4050;
  soilPct = constrain(map(soilRaw, SOIL_RAW_DRY, SOIL_RAW_WET, 0, 100), 0, 100);
#endif
  float t = dht.readTemperature(), h = dht.readHumidity();
  if (!isnan(t)) temp = t;
  if (!isnan(h)) hAire = h;
}

void startPump(int seconds, const char *mode) {
  if (pumpOn || !sensorOk) return;
  seconds = constrain(seconds, 1, MAX_PUMP_S);
  pumpOn = true;
  pumpDur = seconds;
  pumpEnd = millis() + seconds * 1000UL;
  pumpStartPct = soilPct;
  strncpy(pumpMode, mode, sizeof(pumpMode) - 1);
  pumpMode[sizeof(pumpMode) - 1] = 0;
  beep(150);
}

void stopPump() {
  if (!pumpOn) return;
  pumpOn = false;
  beep(300);
  riegoSeq++;
  prefs.putUInt("seq", riegoSeq);
  Riego &r = ring[ringHead];
  r.id = riegoSeq;
  strncpy(r.modo, pumpMode, sizeof(r.modo) - 1);
  r.modo[sizeof(r.modo) - 1] = 0;
  r.durS = pumpDur;
  r.antes = pumpStartPct;
  r.despues = soilPct;
  r.finMs = millis();
  r.epoch = 0;
  ringHead = (ringHead + 1) % 10;
  if (ringCount < 10) ringCount++;
  lastCooldown = millis();
  hadCooldown = true;
}

String hmacHex(const String &msg) {
  uint8_t out[32];
  const mbedtls_md_info_t *info = mbedtls_md_info_from_type(MBEDTLS_MD_SHA256);
  mbedtls_md_context_t ctx;
  mbedtls_md_init(&ctx);
  mbedtls_md_setup(&ctx, info, 1);
  mbedtls_md_hmac_starts(&ctx, (const unsigned char *)DEVICE_KEY, strlen(DEVICE_KEY));
  mbedtls_md_hmac_update(&ctx, (const unsigned char *)msg.c_str(), msg.length());
  mbedtls_md_hmac_finish(&ctx, out);
  mbedtls_md_free(&ctx);
  char hex[65];
  for (int i = 0; i < 32; i++) sprintf(hex + i * 2, "%02x", out[i]);
  hex[64] = 0;
  return String(hex);
}

bool constantTimeEq(const String &a, const String &b) {
  if (a.length() != b.length()) return false;
  uint8_t diff = 0;
  for (size_t i = 0; i < a.length(); i++) diff |= a[i] ^ b[i];
  return diff == 0;
}

void sendJson(int code, const String &body) { server.send(code, "application/json", body); }

bool authorized() {
  if (!server.hasHeader("X-Nonce") || !server.hasHeader("X-Sig")) {
    sendJson(401, "{\"ok\":false,\"error\":\"sin firma\"}");
    return false;
  }
  String nonceStr = server.header("X-Nonce");
  String sig = server.header("X-Sig");
  uint64_t nonce = strtoull(nonceStr.c_str(), nullptr, 10);
  String method = (server.method() == HTTP_GET) ? "GET" : "POST";
  String body = (server.method() == HTTP_GET) ? "" : server.arg("plain");
  String expected = hmacHex(method + "\n" + server.uri() + "\n" + nonceStr + "\n" + body);
  if (!constantTimeEq(expected, sig)) {
    sendJson(401, "{\"ok\":false,\"error\":\"firma invalida\"}");
    return false;
  }
  if (nonce <= lastNonce) {
    sendJson(401, "{\"ok\":false,\"error\":\"nonce repetido\"}");
    return false;
  }
  lastNonce = nonce;
  prefs.putULong64("nonce", lastNonce);
  return true;
}

void handlePing() {
  JsonDocument d;
  d["deviceId"] = DEVICE_ID;
  d["nombre"] = DEVICE_NAME;
  String s; serializeJson(d, s);
  sendJson(200, s);
}

void fillStatus(JsonDocument &d) {
  d["deviceId"] = DEVICE_ID;
  d["humedadSuelo"] = soilPct;
  d["temperatura"] = temp;
  d["humedadAire"] = hAire;
  d["bomba"] = pumpOn;
  d["restanteS"] = pumpOn ? (int)((pumpEnd - millis()) / 1000UL) + 1 : 0;
  d["modo"] = modoAuto ? "auto" : "manual";
  d["umbral"] = umbral;
  d["duracion"] = duracion;
  d["sensorOk"] = sensorOk;
  d["tempOk"] = tempOk();
  d["modoSensor"] = SOIL_DIGITAL ? "digital" : "analogico";
}

void handleStatus() {
  if (!authorized()) return;
  JsonDocument d; fillStatus(d);
  String s; serializeJson(d, s);
  sendJson(200, s);
}

void handlePump() {
  if (!authorized()) return;
  JsonDocument d;
  if (deserializeJson(d, server.arg("plain")) || !d["segundos"].is<int>()) {
    sendJson(400, "{\"ok\":false,\"error\":\"cuerpo invalido\"}");
    return;
  }
  if (!sensorOk) { sendJson(409, "{\"ok\":false,\"error\":\"sensor desconectado\"}"); return; }
  if (pumpOn) { sendJson(409, "{\"ok\":false,\"error\":\"ya hay un riego en curso\"}"); return; }
  startPump(d["segundos"].as<int>(), "manual");
  sendJson(200, "{\"ok\":true}");
}

void handleMode() {
  if (!authorized()) return;
  JsonDocument d;
  if (deserializeJson(d, server.arg("plain")) || !d["modo"].is<const char *>()) {
    sendJson(400, "{\"ok\":false,\"error\":\"cuerpo invalido\"}");
    return;
  }
  String m = d["modo"].as<String>();
  if (m != "auto" && m != "manual") { sendJson(400, "{\"ok\":false,\"error\":\"modo invalido\"}"); return; }
  modoAuto = (m == "auto");
  saveConfig();
  sendJson(200, "{\"ok\":true}");
}

void handleGetConfig() {
  if (!authorized()) return;
  JsonDocument d;
  d["umbral"] = umbral;
  d["duracion"] = duracion;
  d["alarma"] = alarma;
  String s; serializeJson(d, s);
  sendJson(200, s);
}

void handleSetConfig() {
  if (!authorized()) return;
  JsonDocument d;
  if (deserializeJson(d, server.arg("plain")) || !d["umbral"].is<int>() || !d["duracion"].is<int>()) {
    sendJson(400, "{\"ok\":false,\"error\":\"cuerpo invalido\"}");
    return;
  }
  umbral = constrain(d["umbral"].as<int>(), 5, 90);
  duracion = constrain(d["duracion"].as<int>(), 1, MAX_PUMP_S);
  if (d["alarma"].is<bool>()) alarma = d["alarma"].as<bool>();
  saveConfig();
  sendJson(200, "{\"ok\":true}");
}

void handleHistory() {
  if (!authorized()) return;
  JsonDocument d;
  JsonArray arr = d.to<JsonArray>();
  for (int i = 0; i < ringCount; i++) {
    int idx = (ringHead - 1 - i + 20) % 10;
    Riego &r = ring[idx];
    JsonObject o = arr.add<JsonObject>();
    o["id"] = r.id;
    o["modo"] = r.modo;
    o["duracionS"] = r.durS;
    o["humAntes"] = r.antes;
    o["humDespues"] = r.despues;
    o["haceS"] = (millis() - r.finMs) / 1000UL;
  }
  String s; serializeJson(d, s);
  sendJson(200, s);
}

int lastCode = 0;

bool timeOk() { return time(nullptr) > 1700000000; }

int cloudCall(const char *method, const String &url, const String &body, String &resp, bool auth) {
  cloudHttp.setReuse(true);
  cloudHttp.setTimeout(6000);
  cloudHttp.setConnectTimeout(5000);
  if (!cloudHttp.begin(secureClient, url)) { lastCode = -1; return -1; }
  cloudHttp.addHeader("Content-Type", "application/json");
  if (auth) cloudHttp.addHeader("Authorization", "Bearer " + idToken);
  int code = cloudHttp.sendRequest(method, body);
  resp = (code > 0) ? cloudHttp.getString() : String();
  cloudHttp.end();
  lastCode = code;
  if (code != 200) Serial.printf("Nube: %s -> %d %s\n", method, code, resp.substring(0, 120).c_str());
  return code;
}

bool cloudLogin() {
  JsonDocument d;
  d["correo"] = SERVER_EMAIL;
  d["clave"] = SERVER_PASS;
  String body, resp;
  serializeJson(d, body);
  int code = cloudCall("POST", String(SERVER_URL) + "?r=login", body, resp, false);
  if (code != 200) return false;
  JsonDocument r;
  if (deserializeJson(r, resp)) return false;
  idToken = r["token"].as<String>();
  haveToken = idToken.length() > 20;
  tokenAt = millis();
  if (haveToken) Serial.println("Nube: sesión iniciada");
  return haveToken;
}

bool ensureToken() {
  if (haveToken && millis() - tokenAt < 24UL * 60UL * 60UL * 1000UL) return true;
  return cloudLogin();
}

bool cloudState() {
  JsonDocument d;
  long rem = pumpOn ? (long)(pumpEnd - millis()) / 1000L + 1 : 0;
  if (rem < 0) rem = 0;
  d["humedadSuelo"] = soilPct;
  d["temperatura"] = temp;
  d["humedadAire"] = hAire;
  d["bomba"] = pumpOn;
  d["restanteS"] = (int)rem;
  d["modo"] = modoAuto ? "auto" : "manual";
  d["umbral"] = umbral;
  d["duracion"] = duracion;
  d["alarma"] = alarma;
  d["sensorOk"] = sensorOk;
  d["tempOk"] = tempOk();
  d["modoSensor"] = SOIL_DIGITAL ? "digital" : "analogico";
  String body, resp;
  serializeJson(d, body);
  return cloudCall("POST", String(SERVER_URL) + "?r=estado", body, resp, true) == 200;
}

bool cloudReading() {
  JsonDocument d;
  d["humedadSuelo"] = soilPct;
  d["temperatura"] = temp;
  d["humedadAire"] = hAire;
  d["medidoEn"] = (long)time(nullptr);
  String body, resp;
  serializeJson(d, body);
  return cloudCall("POST", String(SERVER_URL) + "?r=lecturas", body, resp, true) == 200;
}

bool cloudRiegos() {
  for (int i = 0; i < ringCount; i++) {
    Riego &r = ring[(ringHead - ringCount + i + 10) % 10];
    if (r.id <= riegoSubido) continue;
    if (millis() - r.finMs < 5000UL) return true;
    if (r.epoch == 0) r.epoch = (uint32_t)time(nullptr) - (millis() - r.finMs) / 1000UL;
    JsonDocument d;
    d["modo"] = r.modo;
    d["duracionS"] = r.durS;
    d["humAntes"] = r.antes;
    d["humDespues"] = r.despues;
    d["regadoEn"] = (long)r.epoch;
    d["uid"] = "esp32";
    String body, resp;
    serializeJson(d, body);
    if (cloudCall("POST", String(SERVER_URL) + "?r=riegos", body, resp, true) != 200) return false;
    riegoSubido = r.id;
    prefs.putUInt("subido", riegoSubido);
    return true;
  }
  return true;
}

bool cloudCommands() {
  String resp;
  if (cloudCall("GET", String(SERVER_URL) + "?r=comandos", "", resp, true) != 200) return false;
  JsonDocument doc;
  if (deserializeJson(doc, resp)) return false;

  for (JsonObject c : doc["comandos"].as<JsonArray>()) {
    long id = c["id"] | 0L;
    const char *tipo = c["tipo"] | "";
    long created = c["creadoEn"] | 0L;
    long age = (long)(time(nullptr) - created);

    String estado = "hecho", res = "ok";
    int kind = 0, seg = 0, nuevoUmbral = 0, nuevaDur = 0;
    bool nuevoModoAuto = true, nuevaAlarma = alarma;

    if (created > 0 && age > CMD_MAX_AGE_S) { estado = "expirado"; res = "orden vencida"; }
    else if (!strcmp(tipo, "riego")) {
      seg = c["segundos"] | 0;
      if (seg < 1 || seg > MAX_PUMP_S) { estado = "error"; res = "segundos invalidos"; }
      else if (!sensorOk) { estado = "error"; res = "sensor desconectado"; }
      else if (pumpOn) { estado = "error"; res = "ya hay un riego en curso"; }
      else kind = 1;
    } else if (!strcmp(tipo, "modo")) {
      String m = c["modo"] | "";
      if (m == "auto" || m == "manual") { nuevoModoAuto = (m == "auto"); kind = 2; }
      else { estado = "error"; res = "modo invalido"; }
    } else if (!strcmp(tipo, "config")) {
      nuevoUmbral = c["umbral"] | 0;
      nuevaDur = c["duracion"] | 0;
      nuevaAlarma = c["alarma"] | alarma;
      if (nuevoUmbral < 5 || nuevoUmbral > 90 || nuevaDur < 1 || nuevaDur > MAX_PUMP_S) {
        estado = "error"; res = "valores fuera de rango";
      } else kind = 3;
    } else { estado = "error"; res = "tipo desconocido"; }

    JsonDocument d;
    d["id"] = id;
    d["estado"] = estado;
    d["resultado"] = res;
    String body, r2;
    serializeJson(d, body);
    if (cloudCall("POST", String(SERVER_URL) + "?r=comando_hecho", body, r2, true) != 200) return false;

    Serial.printf("Nube: orden %s -> %s (%s)\n", tipo, estado.c_str(), res.c_str());
    if (kind == 1) startPump(seg, "manual");
    else if (kind == 2) { modoAuto = nuevoModoAuto; saveConfig(); }
    else if (kind == 3) { umbral = nuevoUmbral; duracion = nuevaDur; alarma = nuevaAlarma; saveConfig(); }
    lastCloudState = 0;
  }
  return true;
}

void cloudFail() {
  cloudOk = false;
  if (lastCode == 401 || lastCode == 403) haveToken = false;
  if (cloudFails < 5) cloudFails++;
  cloudRetryAt = millis() + min((unsigned long)60000UL, (unsigned long)(4000UL << cloudFails));
}

void cloudLoop() {
  if (WiFi.status() != WL_CONNECTED || !timeOk()) return;
  unsigned long now = millis();
  if ((long)(now - cloudRetryAt) < 0) return;
  if (!ensureToken()) { cloudFail(); return; }
  bool ok;
  if (now - lastCloudCmd >= CLOUD_CMD_MS) { lastCloudCmd = now; ok = cloudCommands(); }
  else if (now - lastCloudState >= (pumpOn ? 3000UL : CLOUD_STATE_MS)) { lastCloudState = now; ok = cloudState(); }
  else if (now - lastCloudReading >= CLOUD_READING_MS) { lastCloudReading = now; ok = cloudReading(); }
  else ok = cloudRiegos();
  if (ok) { cloudFails = 0; cloudOk = true; } else cloudFail();
}

void ensureWifi() {
  static unsigned long lastTry = 0;
  if (WiFi.status() == WL_CONNECTED) return;
  if (millis() - lastTry < 10000UL) return;
  lastTry = millis();
  Serial.println("WiFi caído, reconectando...");
  WiFi.disconnect();
  WiFi.begin(WIFI_SSID, WIFI_PASS);
}

void drawOled() {
  if (!oledOk) return;
  oled.clearDisplay();
  oled.setTextColor(SSD1306_WHITE);
  oled.setTextSize(1);
  oled.setCursor(0, 0);
  oled.print("Verdi  ");
  oled.print(WiFi.status() == WL_CONNECTED ? (cloudOk ? "WiFi+Nube" : "WiFi OK") : "sin WiFi");
  oled.setTextSize(2);
  oled.setCursor(0, 16);
  oled.print("Suelo ");
#if SOIL_DIGITAL
  oled.print(soilPct < umbral ? "SECA" : "HUM");
#else
  oled.print(sensorOk ? String(soilPct) + "%" : String("--"));
#endif
  oled.setTextSize(1);
  oled.setCursor(0, 40);
  oled.print("T ");
  oled.print(temp, 0);
  oled.print("C  Aire ");
  oled.print(hAire, 0);
  oled.print("%");
  oled.setCursor(0, 52);
  oled.print(WiFi.status() == WL_CONNECTED ? WiFi.localIP().toString() : String("..."));
  oled.print(pumpOn ? "  RIEGO" : (modoAuto ? "  AUTO" : "  MANUAL"));
  oled.display();
}

void handleSerial() {
  if (!Serial.available()) return;
  String line = Serial.readStringUntil('\n');
  line.trim();
  line.toUpperCase();
  if (line.length() == 0) return;
  if (line == "STATUS") {
    Serial.printf("Suelo: %d%% (crudo %d)%s | T: %.1fC | Aire: %.0f%% | Riego: %s | Modo: %s | Umbral: %d%% | Duracion: %ds | LED: %s | Nube: %s | IP: %s\n",
                  soilPct, soilRaw, sensorOk ? "" : " [SENSOR DESCONECTADO]", temp, hAire,
                  pumpOn ? "ON" : "OFF", modoAuto ? "AUTO" : "MANUAL", umbral, duracion,
                  !sensorOk ? "falla" : (soilPct < umbral ? "ROJO (seca)" : (tempOk() ? "VERDE (ok)" : "ninguno (temp fuera de rango)")),
                  cloudOk ? "OK" : "sin conexion", WiFi.localIP().toString().c_str());
  } else if (line.startsWith("PUMP ")) {
    int s = line.substring(5).toInt();
    if (s < 1 || s > MAX_PUMP_S) { Serial.println("ERROR: segundos entre 1 y 30"); return; }
    if (pumpOn) { Serial.println("ERROR: ya hay un riego en curso"); return; }
    if (!sensorOk) { Serial.println("ERROR: sensor desconectado"); return; }
    startPump(s, "manual");
    Serial.printf("OK: regando %d s\n", s);
  } else if (line == "MODE AUTO" || line == "MODE MANUAL") {
    modoAuto = (line == "MODE AUTO");
    saveConfig();
    Serial.println(modoAuto ? "OK: modo AUTO" : "OK: modo MANUAL");
  } else if (line.startsWith("CONFIG ")) {
    int u = 0, d = 0;
    if (sscanf(line.c_str(), "CONFIG %d %d", &u, &d) == 2 && u >= 5 && u <= 90 && d >= 1 && d <= MAX_PUMP_S) {
      umbral = u; duracion = d; saveConfig();
      Serial.println("OK: configuración guardada");
    } else {
      Serial.println("ERROR: uso CONFIG <umbral 5-90> <duracion 1-30>");
    }
  } else if (line == "RESETNONCE") {

    lastNonce = 0;
    prefs.putULong64("nonce", 0);
    Serial.println("OK: nonce reiniciado. Vuelve a vincular desde la app.");
  } else {
    Serial.println("Comandos: STATUS | PUMP <seg> | MODE AUTO|MANUAL | CONFIG <umbral> <duracion> | RESETNONCE | HELP");
  }
}

static const char DIAG_PAGE[] PROGMEM = R"HTML(<!doctype html><html lang=es><head><meta charset=utf-8>
<meta name=viewport content="width=device-width,initial-scale=1"><title>Verdi - Diagnostico</title>
<style>
body{margin:0;font-family:system-ui,Arial,sans-serif;background:#E9EFEA;color:#1D2B1F}
header{background:#2E7D32;color:#fff;padding:16px 18px}header h1{margin:0;font-size:20px}
.wrap{padding:14px;max-width:620px;margin:0 auto}
.card{background:#fff;border:1px solid #DDE5DE;border-radius:14px;padding:14px;margin-bottom:12px}
.card h2{margin:0 0 8px;font-size:12px;color:#2E7D32;text-transform:uppercase;letter-spacing:.5px}
.row{display:flex;justify-content:space-between;padding:6px 0;border-bottom:1px solid #F0F3F0}
.row:last-child{border-bottom:0}.row span{color:#6B776D}.row b{font-weight:700}
.ok{color:#2E7D32}.bad{color:#C62828}
footer{text-align:center;color:#6B776D;font-size:12px;padding:8px}
</style></head><body>
<header><h1>Verdi - Diagnostico</h1><small id=dev>verdi-esp32-01</small></header>
<div class=wrap>
<div class=card><h2>Conexion</h2>
<div class=row><span>WiFi</span><b id=wifi>-</b></div>
<div class=row><span>Red (SSID)</span><b id=ssid>-</b></div>
<div class=row><span>IP</span><b id=ip>-</b></div>
<div class=row><span>Senal</span><b id=rssi>-</b></div>
<div class=row><span>Nube (sesion)</span><b id=sesion>-</b></div>
<div class=row><span>Nube (estado)</span><b id=nube>-</b></div>
<div class=row><span>Ultimo codigo HTTP</span><b id=cod>-</b></div>
<div class=row><span>Hora sincronizada</span><b id=hora>-</b></div>
<div class=row><span>Encendido hace</span><b id=up>-</b></div></div>
<div class=card><h2>Sensores</h2>
<div class=row><span>Humedad del suelo</span><b id=suelo>-</b></div>
<div class=row><span>Temperatura</span><b id=temp>-</b></div>
<div class=row><span>Humedad del aire</span><b id=aire>-</b></div>
<div class=row><span>Sensor</span><b id=sok>-</b></div></div>
<div class=card><h2>Riego</h2>
<div class=row><span>Estado</span><b id=riego>-</b></div>
<div class=row><span>Modo</span><b id=modo>-</b></div>
<div class=row><span>Umbral</span><b id=umbral>-</b></div>
<div class=row><span>Duracion</span><b id=dur>-</b></div></div></div>
<footer>Se actualiza sola - puerto 8080 - <span id=mem></span></footer>
<script>
function C(e,o){e.className=o?'ok':'bad'}
function F(s){s|=0;var h=s/3600|0,m=(s%3600)/60|0;return h?h+' h '+m+' min':(m?m+' min':s+' s')}
async function t(){try{
var r=await fetch('/datos',{cache:'no-store'}),d=await r.json(),w=d.wifi,n=d.nube,s=d.sensor,g=d.riego;
dev.textContent='verdi-esp32-01 - sensor '+s.modoSensor;
wifi.textContent=w.conectado?'Conectado':'Sin WiFi';C(wifi,w.conectado);
ssid.textContent=w.ssid||'-';ip.textContent=w.ip||'-';rssi.textContent=w.conectado?w.rssi+' dBm':'-';
sesion.textContent=n.sesion?'Iniciada':'Sin sesion';C(sesion,n.sesion);
nube.textContent=n.ok?'OK':'Sin conexion';C(nube,n.ok);
cod.textContent=n.ultimoCodigo+(n.fallos?(' - '+n.fallos+' fallos'):'');C(cod,n.ultimoCodigo===200||n.ultimoCodigo===0);
hora.textContent=n.horaOk?'Si':'No (falta NTP)';C(hora,n.horaOk);
up.textContent=F(d.uptimeS);
suelo.textContent=s.modoSensor==='digital'?(s.seca?'Seca':'Humeda'):(s.humedadSuelo+' %');
temp.textContent=s.temperatura.toFixed(0)+' C';aire.textContent=s.humedadAire.toFixed(0)+' %';
sok.textContent=s.sensorOk?'OK':'Desconectado';C(sok,s.sensorOk);
riego.textContent=g.enCurso?('En curso - '+g.restanteS+' s'):'Detenido';
modo.textContent=g.modo==='auto'?'Automatico':'Manual';
umbral.textContent=s.umbral+' %';dur.textContent=g.duracion+' s';
mem.textContent='RAM libre '+(d.memLibre/1024|0)+' KB';
}catch(e){wifi.textContent='Sin respuesta'}}
t();setInterval(t,2000);
</script></body></html>)HTML";

void handleDiagPage() {
  webDiag.send_P(200, "text/html", DIAG_PAGE);
}

void handleDiagData() {
  JsonDocument d;
  bool wifiUp = WiFi.status() == WL_CONNECTED;
  JsonObject w = d["wifi"].to<JsonObject>();
  w["conectado"] = wifiUp;
  w["ssid"] = wifiUp ? WiFi.SSID() : String("");
  w["ip"] = wifiUp ? WiFi.localIP().toString() : String("");
  w["rssi"] = wifiUp ? WiFi.RSSI() : 0;
  JsonObject n = d["nube"].to<JsonObject>();
  n["sesion"] = haveToken;
  n["ok"] = cloudOk;
  n["ultimoCodigo"] = lastCode;
  n["fallos"] = cloudFails;
  n["horaOk"] = timeOk();
  d["uptimeS"] = millis() / 1000UL;
  d["memLibre"] = ESP.getFreeHeap();
  JsonObject s = d["sensor"].to<JsonObject>();
  s["modoSensor"] = SOIL_DIGITAL ? "digital" : "analogico";
  s["humedadSuelo"] = soilPct;
  s["seca"] = soilPct < umbral;
  s["temperatura"] = temp;
  s["humedadAire"] = hAire;
  s["sensorOk"] = sensorOk;
  s["tempOk"] = tempOk();
  s["umbral"] = umbral;
  JsonObject r = d["riego"].to<JsonObject>();
  r["enCurso"] = pumpOn;
  r["restanteS"] = pumpOn ? (int)((pumpEnd - millis()) / 1000UL) + 1 : 0;
  r["modo"] = modoAuto ? "auto" : "manual";
  r["duracion"] = duracion;
  String out;
  serializeJson(d, out);
  webDiag.sendHeader("Access-Control-Allow-Origin", "*");
  webDiag.send(200, "application/json", out);
}

void setup() {
  Serial.begin(115200);
  pinMode(PIN_LED_ROJO, OUTPUT);
  pinMode(PIN_LED_VERDE, OUTPUT);
  pinMode(PIN_LED_AMARILLO, OUTPUT);
  pinMode(PIN_BUZZER, OUTPUT);
  pinMode(PIN_SOIL_DO, INPUT);
  ledTest();
  analogReadResolution(12);
  dht.begin();
  loadConfig();

  oledOk = oled.begin(SSD1306_SWITCHCAPVCC, 0x3C);
  if (!oledOk) Serial.println("OLED no encontrada (se continúa sin pantalla)");

  setenv("TZ", "UTC0", 1);
  tzset();
  configTime(0, 0, "pool.ntp.org", "time.google.com");
  secureClient.setInsecure();
  WiFi.mode(WIFI_STA);
  WiFi.setAutoReconnect(true);
  WiFi.begin(WIFI_SSID, WIFI_PASS);
  unsigned long t0 = millis();
  while (WiFi.status() != WL_CONNECTED && millis() - t0 < 15000UL) { delay(300); Serial.print("."); }
  Serial.println();
  if (WiFi.status() == WL_CONNECTED) {
    Serial.print("IP: ");
    Serial.println(WiFi.localIP());
    Serial.printf("Diagnostico web: http://%s:8080/\n", WiFi.localIP().toString().c_str());
    if (MDNS.begin("verdi")) {
      MDNS.addService("http", "tcp", 80);
      MDNS.addServiceTxt("http", "tcp", "device", DEVICE_ID);
    }
  } else {
    Serial.println("Sin WiFi: el riego automático sigue funcionando.");
  }

  const char *headers[] = {"X-Nonce", "X-Sig"};
  server.collectHeaders(headers, 2);
  server.on("/ping", HTTP_GET, handlePing);
  server.on("/status", HTTP_GET, handleStatus);
  server.on("/pump", HTTP_POST, handlePump);
  server.on("/mode", HTTP_POST, handleMode);
  server.on("/config", HTTP_GET, handleGetConfig);
  server.on("/config", HTTP_POST, handleSetConfig);
  server.on("/history", HTTP_GET, handleHistory);
  server.onNotFound([]() { sendJson(404, "{\"ok\":false,\"error\":\"no existe\"}"); });
  server.begin();

  webDiag.on("/", HTTP_GET, handleDiagPage);
  webDiag.on("/datos", HTTP_GET, handleDiagData);
  webDiag.onNotFound([]() { webDiag.send(404, "text/plain", "no existe"); });
  webDiag.begin();

  readSensors();
  Serial.println("Verdi listo. Escribe HELP para ver los comandos.");
}

void loop() {
  server.handleClient();
  webDiag.handleClient();
  handleSerial();
  ensureWifi();
  cloudLoop();

  unsigned long now = millis();
  if (now - lastRead >= READ_MS) {
    lastRead = now;
    readSensors();

    if (!pumpOn && ringCount > 0) {
      Riego &last = ring[(ringHead + 9) % 10];
      if (now - last.finMs < READ_MS * 2) last.despues = soilPct;
    }

    if (modoAuto && !pumpOn && sensorOk && soilPct < umbral &&
        (!hadCooldown || now - lastCooldown >= COOLDOWN_MS)) {
      startPump(duracion, "auto");
    }
  }

  if (pumpOn && ((long)(now - pumpEnd) >= 0 || !sensorOk)) stopPump();
  updateLeds();
  if (now - lastOled >= 1000UL) { lastOled = now; drawOled(); }
}
