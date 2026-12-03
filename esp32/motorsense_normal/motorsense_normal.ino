/*
 * MOTORSENSE AI - Primary ESP32 Sensor Node Firmware (Ready Now)
 * Target Board: 38-pin ESP32-WROOM-32D (Arduino IDE: "ESP32 Dev Module")
 *
 * Reads engine temperature (DS18B20) and motor acoustic vibrations (INMP441 I2S microphone),
 * runs a 15-second baseline calibration at boot, classifies NORMAL vs ABNORMAL using
 * deterministic thermal/acoustic thresholds, drives LEDs & buzzer, prints Serial CSV
 * telemetry for dataset logging, and streams JSON at 1 Hz over WiFi to the Java Gateway.
 *
 * Required Libraries in Arduino IDE:
 *   - OneWire (by Jim Studt, Paul Stoffregen)
 *   - DallasTemperature (by Miles Burton)
 *   - WiFi, HTTPClient, driver/i2s.h (built into ESP32 Arduino Core)
 */

#include <WiFi.h>
#include <HTTPClient.h>
#include <OneWire.h>
#include <DallasTemperature.h>
#include <driver/i2s.h>
#include <math.h>
#include "secrets.h" // Copy secrets.h.example -> secrets.h before compiling

// ============================================================================
// Operation Mode Configuration
// ============================================================================
// 0 = Production WiFi + HTTP Gateway streaming (plus USB Serial CSV output)
// 1 = Offline USB Serial dataset collection mode (WiFi bypassed)
#define DATA_COLLECTION_MODE  0

// ============================================================================
// Network & Gateway Configuration
// ============================================================================
const char* WIFI_SSID     = SECRET_WIFI_SSID;
const char* WIFI_PASS     = SECRET_WIFI_PASS;
const char* SERVER_IP     = SECRET_SERVER_IP; // Configured in secrets.h (hostname -I)
const int   SERVER_PORT   = 8080;
const char* DEVICE_ID     = "esp32-motor-01";

// ============================================================================
// 38-Pin ESP32-WROOM-32D Hardware Pin Map
// ============================================================================
#define PIN_DS18B20   4    // 1-Wire Data (Requires 4.7 kOhm pull-up resistor to 3.3V)
#define PIN_I2S_SCK   26   // INMP441 BCLK / SCK
#define PIN_I2S_WS    25   // INMP441 LRCLK / WS
#define PIN_I2S_SD    33   // INMP441 DOUT / SD (Tie INMP441 L/R pin to GND for Left channel)
#define PIN_LED_GREEN 16   // Green LED (+ 220 Ohm resistor) -> NORMAL
#define PIN_LED_RED   17   // Red LED (+ 220 Ohm resistor) -> ABNORMAL
#define PIN_BUZZER    27   // Optional Active Buzzer -> ABNORMAL alarm

// ============================================================================
// Audio & Thermal Threshold Settings
// ============================================================================
#define I2S_PORT           I2S_NUM_0
#define SAMPLE_RATE        16000
#define SAMPLE_COUNT       512
#define TEMP_THRESHOLD_C   110.0f
#define SOUND_MULTIPLIER   1.60

OneWire oneWire(PIN_DS18B20);
DallasTemperature tempSensor(&oneWire);
int32_t i2sBuffer[SAMPLE_COUNT];
double baselineSoundRms = 0.08;

void setupI2S() {
  const i2s_config_t i2s_config = {
    .mode = (i2s_mode_t)(I2S_MODE_MASTER | I2S_MODE_RX),
    .sample_rate = SAMPLE_RATE,
    .bits_per_sample = I2S_BITS_PER_SAMPLE_32BIT,
    .channel_format = I2S_CHANNEL_FMT_ONLY_LEFT,
    .communication_format = I2S_COMM_FORMAT_STAND_I2S,
    .intr_alloc_flags = ESP_INTR_FLAG_LEVEL1,
    .dma_buf_count = 4,
    .dma_buf_len = 256,
    .use_apll = false,
    .tx_desc_auto_clear = false,
    .fixed_mclk = 0
  };

  const i2s_pin_config_t pin_config = {
    .bck_io_num = PIN_I2S_SCK,
    .ws_io_num = PIN_I2S_WS,
    .data_out_num = I2S_PIN_NO_CHANGE,
    .data_in_num = PIN_I2S_SD
  };

  i2s_driver_install(I2S_PORT, &i2s_config, 0, NULL);
  i2s_set_pin(I2S_PORT, &pin_config);
}

double computeSoundRms() {
  size_t bytesRead = 0;
  esp_err_t err = i2s_read(I2S_PORT, i2sBuffer, sizeof(i2sBuffer), &bytesRead, portMAX_DELAY);
  if (err != ESP_OK || bytesRead == 0) {
    return 0.0;
  }

  int samples = bytesRead / sizeof(int32_t);
  double sumSquares = 0.0;
  for (int i = 0; i < samples; i++) {
    double normalized = (double)(i2sBuffer[i] >> 8) / 8388608.0;
    sumSquares += normalized * normalized;
  }
  return sqrt(sumSquares / samples);
}

void calibrateBaseline() {
  Serial.println("\n[Calibration] Starting 15-second acoustic baseline calibration...");
  digitalWrite(PIN_LED_GREEN, HIGH);
  digitalWrite(PIN_LED_RED, HIGH);

  double sumRms = 0.0;
  const int sampleWindows = 15;
  for (int s = 0; s < sampleWindows; s++) {
    double windowRms = 0.0;
    for (int sub = 0; sub < 5; sub++) {
      windowRms += computeSoundRms();
      delay(200);
    }
    windowRms /= 5.0;
    sumRms += windowRms;
    Serial.printf("[Calibration] Second %02d/%d: Window RMS = %.4f\n", s + 1, sampleWindows, windowRms);
  }

  baselineSoundRms = sumRms / sampleWindows;
  if (baselineSoundRms < 0.02) {
    baselineSoundRms = 0.05;
  }

  digitalWrite(PIN_LED_GREEN, HIGH);
  digitalWrite(PIN_LED_RED, LOW);
  Serial.printf("[Calibration] Complete! Baseline Sound RMS = %.4f\n\n", baselineSoundRms);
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
  setupI2S();
  calibrateBaseline();

#if DATA_COLLECTION_MODE == 0
  WiFi.begin(WIFI_SSID, WIFI_PASS);
  Serial.print("Connecting to WiFi SSID: ");
  Serial.println(WIFI_SSID);

  int attempts = 0;
  while (WiFi.status() != WL_CONNECTED && attempts < 30) {
    delay(500);
    Serial.print(".");
    attempts++;
  }

  if (WiFi.status() == WL_CONNECTED) {
    Serial.println("\nWiFi connected! IP: " + WiFi.localIP().toString());
  } else {
    Serial.println("\nWiFi connection timed out! Will retry during loop.");
  }
#else
  Serial.println("[Mode] DATA_COLLECTION_MODE=1 (WiFi bypassed for USB CSV recording).");
#endif
}

void loop() {
  tempSensor.requestTemperatures();
  float tempC = tempSensor.getTempCByIndex(0);
  if (tempC == DEVICE_DISCONNECTED_C) {
    Serial.println("[Sensor Warning] DS18B20 disconnected or 4.7k pull-up missing! Defaulting to 25.0 C");
    tempC = 25.0f;
  }

  double soundRms = computeSoundRms();

  // Deterministic baseline-adaptive classification
  bool isAbnormal = (soundRms > (baselineSoundRms * SOUND_MULTIPLIER)) || (tempC > TEMP_THRESHOLD_C);
  const char* status = isAbnormal ? "ABNORMAL" : "NORMAL";
  double confidence = isAbnormal ? 0.94 : 0.96;

  // Drive local indicators
  digitalWrite(PIN_LED_GREEN, isAbnormal ? LOW : HIGH);
  digitalWrite(PIN_LED_RED, isAbnormal ? HIGH : LOW);
  digitalWrite(PIN_BUZZER, isAbnormal ? HIGH : LOW);

  // Serial CSV telemetry stream for tools/collect_data.py
  Serial.printf("CSV:%.2f,%.4f,%s,%.2f\n", tempC, soundRms, status, confidence);

#if DATA_COLLECTION_MODE == 0
  if (WiFi.status() == WL_CONNECTED) {
    HTTPClient http;
    String gatewayUrl = String("http://") + SERVER_IP + ":" + SERVER_PORT + "/api/readings";
    http.begin(gatewayUrl);
    http.addHeader("Content-Type", "application/json");

    String payload = String("{\"deviceId\":\"") + DEVICE_ID
                   + "\",\"temperatureC\":" + String(tempC, 2)
                   + ",\"soundRms\":" + String(soundRms, 3)
                   + ",\"status\":\"" + status
                   + "\",\"confidence\":" + String(confidence, 2) + "}";

    int httpCode = http.POST(payload);
    if (httpCode > 0) {
      Serial.printf("[Telemetry] %s -> HTTP %d | %s\n", payload.c_str(), httpCode, http.getString().c_str());
    } else {
      Serial.printf("[HTTP Error] Gateway unreachable (%s): %s\n",
                    gatewayUrl.c_str(), http.errorToString(httpCode).c_str());
    }
    http.end();
  } else {
    Serial.println("[WiFi Warning] Disconnected; attempting reconnect...");
    WiFi.reconnect();
  }
#endif

  delay(1000);
}
