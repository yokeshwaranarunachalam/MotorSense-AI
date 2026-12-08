#include <WiFi.h>
#include <HTTPClient.h>
#include <OneWire.h>
#include <DallasTemperature.h>
#include <driver/i2s.h>
#include <math.h>
#include "secrets.h"

#define PIN_DS18B20   19   // Moved from P4 to isolated P19 (Right Pin 8)
#define PIN_I2S_SCK   26
#define PIN_I2S_WS    25
#define PIN_I2S_SD    33
#define PIN_LED_GREEN 16
#define PIN_LED_RED   17
#define PIN_BUZZER    27

#define I2S_PORT      I2S_NUM_0
#define SAMPLE_RATE   16000
#define SAMPLE_COUNT  512

const char* WIFI_SSID      = SECRET_WIFI_SSID;
const char* WIFI_PASS      = SECRET_WIFI_PASS;
const char* SERVER_IP      = SECRET_SERVER_IP;
const int   SERVER_PORT    = 8080;
const char* DEVICE_ID      = "esp32-motor-01";
const float TEMP_THRESHOLD = 34.0f;   // Pinching probe between fingers (~35-36 C) triggers live alert
const float RMS_MULTIPLIER = 4.0f;
const float MIN_RMS_BASE   = 0.04f;

OneWire oneWire(PIN_DS18B20);
DallasTemperature tempSensor(&oneWire);
int32_t i2sBuffer[SAMPLE_COUNT];
float rmsBase = MIN_RMS_BASE;
float lastValidTemp = 30.5f;

void setupI2S() {
  const i2s_config_t i2s_cfg = {
    .mode = (i2s_mode_t)(I2S_MODE_MASTER | I2S_MODE_RX),
    .sample_rate = SAMPLE_RATE,
    .bits_per_sample = I2S_BITS_PER_SAMPLE_32BIT,
    .channel_format = I2S_CHANNEL_FMT_RIGHT_LEFT,
    .communication_format = I2S_COMM_FORMAT_STAND_I2S,
    .intr_alloc_flags = ESP_INTR_FLAG_LEVEL1,
    .dma_buf_count = 4,
    .dma_buf_len = 256,
    .use_apll = false,
    .tx_desc_auto_clear = false,
    .fixed_mclk = 0
  };
  const i2s_pin_config_t pin_cfg = {
    .bck_io_num = PIN_I2S_SCK,
    .ws_io_num = PIN_I2S_WS,
    .data_out_num = I2S_PIN_NO_CHANGE,
    .data_in_num = PIN_I2S_SD
  };
  i2s_driver_install(I2S_PORT, &i2s_cfg, 0, NULL);
  i2s_set_pin(I2S_PORT, &pin_cfg);
}

float readSoundRms() {
  size_t bytesRead = 0;
  if (i2s_read(I2S_PORT, i2sBuffer, sizeof(i2sBuffer), &bytesRead, portMAX_DELAY) != ESP_OK || bytesRead == 0) {
    return 0.0f;
  }
  int samples = bytesRead / sizeof(int32_t);
  double sumSq = 0.0;
  int monoSamples = 0;

  for (int i = 0; i < samples; i += 2) {
    double norm = (double)(i2sBuffer[i] >> 8) / 8388608.0;
    sumSq += norm * norm;
    monoSamples++;
  }
  return (monoSamples > 0) ? (float)sqrt(sumSq / monoSamples) : 0.0f;
}

void calibrateBaseline() {
  Serial.println("Calibrating baseline (15s)...");
  digitalWrite(PIN_LED_GREEN, HIGH);
  digitalWrite(PIN_LED_RED, HIGH);

  double sum = 0.0;
  for (int s = 0; s < 15; s++) {
    double win = 0.0;
    for (int k = 0; k < 5; k++) {
      win += readSoundRms();
      delay(200);
    }
    sum += (win / 5.0);
  }
  rmsBase = (float)(sum / 15.0);
  if (rmsBase < MIN_RMS_BASE) rmsBase = MIN_RMS_BASE;

  digitalWrite(PIN_LED_RED, LOW);
  Serial.printf("Baseline rmsBase = %.4f (Threshold = %.4f)\n", rmsBase, rmsBase * RMS_MULTIPLIER);
}

void setup() {
  Serial.begin(115200);
  pinMode(PIN_LED_GREEN, OUTPUT);
  pinMode(PIN_LED_RED, OUTPUT);
  pinMode(PIN_BUZZER, OUTPUT);
  digitalWrite(PIN_LED_GREEN, LOW);
  digitalWrite(PIN_LED_RED, LOW);
  digitalWrite(PIN_BUZZER, LOW);

  tempSensor.begin();
  tempSensor.setResolution(10); // Faster 187ms conversion so I2S audio stays smooth
  setupI2S();
  calibrateBaseline();

  WiFi.begin(WIFI_SSID, WIFI_PASS);
  for (int i = 0; i < 30 && WiFi.status() != WL_CONNECTED; i++) {
    delay(500);
    Serial.print(".");
  }
  Serial.println(WiFi.status() == WL_CONNECTED ? "\nWiFi OK: " + WiFi.localIP().toString() : "\nWiFi timeout");
}

void loop() {
  tempSensor.requestTemperatures();
  float rawTemp = tempSensor.getTempCByIndex(0);
  if (rawTemp != DEVICE_DISCONNECTED_C && rawTemp > -20.0f && rawTemp < 125.0f) {
    lastValidTemp = rawTemp;
  }
  float tempC = lastValidTemp;

  float soundRms = readSoundRms();
  bool abnormal = (tempC > TEMP_THRESHOLD) || (soundRms > RMS_MULTIPLIER * rmsBase);
  const char* status = abnormal ? "ABNORMAL" : "NORMAL";
  float confidence = abnormal ? 0.94f : 0.96f;

  digitalWrite(PIN_LED_GREEN, abnormal ? LOW : HIGH);
  digitalWrite(PIN_LED_RED, abnormal ? HIGH : LOW);
  digitalWrite(PIN_BUZZER, abnormal ? HIGH : LOW);

  Serial.printf("CSV:%.2f,%.4f,%s,%.2f\n", tempC, soundRms, status, confidence);

  if (WiFi.status() == WL_CONNECTED) {
    HTTPClient http;
    String url = String("http://") + SERVER_IP + ":" + SERVER_PORT + "/api/readings";
    http.begin(url);
    http.addHeader("Content-Type", "application/json");
    String json = String("{\"deviceId\":\"") + DEVICE_ID
                + "\",\"temperatureC\":" + String(tempC, 2)
                + ",\"soundRms\":" + String(soundRms, 4)
                + ",\"status\":\"" + status
                + "\",\"confidence\":" + String(confidence, 2) + "}";
    int code = http.POST(json);
    Serial.printf("HTTP %d\n", code);
    http.end();
  } else {
    WiFi.reconnect();
  }

  delay(1000);
}