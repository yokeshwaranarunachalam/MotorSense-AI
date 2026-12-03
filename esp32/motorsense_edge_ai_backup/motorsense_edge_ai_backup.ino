/*
 * MOTORSENSE AI - Backup ESP32 Firmware (Optional Edge Impulse TinyML Upgrade)
 * Target Board: 38-pin ESP32-WROOM-32D (Arduino IDE: "ESP32 Dev Module")
 *
 * Uses the exact same sensor wiring, Serial CSV format, and HTTP JSON Gateway contract
 * as motorsense_normal.ino, with a compile-time guard (#define EDGE_AI_MODEL_READY)
 * ready for an exported Edge Impulse Arduino C++ library.
 *
 * How to Enable On-Device TinyML Inference:
 *   1. Collect normal/abnormal datasets using tools/collect_data.py.
 *   2. Train and export an int8-quantized Arduino .zip library from Edge Impulse Studio
 *      (see EDGE_IMPULSE_GUIDE.md).
 *   3. In Arduino IDE: Sketch -> Include Library -> Add .ZIP Library...
 *   4. Replace <MOTORSENSE_inferencing.h> below with your exported header name.
 *   5. Change `#define EDGE_AI_MODEL_READY 0` to `1` and upload.
 */

#include <WiFi.h>
#include <HTTPClient.h>
#include <OneWire.h>
#include <DallasTemperature.h>
#include <driver/i2s.h>
#include <math.h>

// Set to 1 ONLY after installing your Edge Impulse Arduino library zip
#define EDGE_AI_MODEL_READY 0

#if EDGE_AI_MODEL_READY == 1
  #include <MOTORSENSE_inferencing.h>
#endif

// ============================================================================
// Network & Gateway Configuration
// ============================================================================
const char* WIFI_SSID     = "YOUR_WIFI_SSID";
const char* WIFI_PASS     = "YOUR_WIFI_PASSWORD";
const char* SERVER_IP     = "10.75.17.191"; // Update to your host PC's LAN IP (hostname -I)
const int   SERVER_PORT   = 8080;
const char* DEVICE_ID     = "esp32-edge-ai-01";

// ============================================================================
// 38-Pin ESP32-WROOM-32D Hardware Pin Map (Identical to Primary Sketch)
// ============================================================================
#define PIN_DS18B20   4    // 1-Wire Data (Requires 4.7 kOhm pull-up resistor to 3.3V)
#define PIN_I2S_SCK   26   // INMP441 BCLK / SCK
#define PIN_I2S_WS    25   // INMP441 LRCLK / WS
#define PIN_I2S_SD    33   // INMP441 DOUT / SD (Tie L/R to GND for Left channel)
#define PIN_LED_GREEN 16   // Green LED (+ 220 Ohm resistor) -> NORMAL
#define PIN_LED_RED   17   // Red LED (+ 220 Ohm resistor) -> ABNORMAL
#define PIN_BUZZER    27   // Optional Active Buzzer -> ABNORMAL alarm

#define I2S_PORT           I2S_NUM_0
#define SAMPLE_RATE        16000
#define SAMPLE_COUNT       512
#define TEMP_THRESHOLD_C   110.0f

OneWire oneWire(PIN_DS18B20);
DallasTemperature tempSensor(&oneWire);
int32_t i2sBuffer[SAMPLE_COUNT];
double baselineSoundRms = 0.08;

// Shared feature buffer for Edge Impulse signal_t callback
static float mlFeatures[2] = { 25.0f, 0.05f };

int getFeatureData(size_t offset, size_t length, float *out_ptr) {
  for (size_t i = 0; i < length; i++) {
    size_t idx = offset + i;
    out_ptr[i] = (idx < 2) ? mlFeatures[idx] : 0.0f;
  }
  return 0;
}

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
  Serial.println("\n[Calibration] Starting 15-second baseline calibration...");
  digitalWrite(PIN_LED_GREEN, HIGH);
  digitalWrite(PIN_LED_RED, HIGH);
  double sumRms = 0.0;
  for (int s = 0; s < 15; s++) {
    double windowRms = 0.0;
    for (int sub = 0; sub < 5; sub++) {
      windowRms += computeSoundRms();
      delay(200);
    }
    sumRms += (windowRms / 5.0);
  }
  baselineSoundRms = sumRms / 15.0;
  if (baselineSoundRms < 0.02) baselineSoundRms = 0.05;
  digitalWrite(PIN_LED_GREEN, HIGH);
  digitalWrite(PIN_LED_RED, LOW);
  Serial.printf("[Calibration] Baseline Sound RMS = %.4f\n", baselineSoundRms);
}

void setup() {
  Serial.begin(115200);
  Serial.printf("[Memory] Free Heap at boot: %u bytes\n", ESP.getFreeHeap());

  pinMode(PIN_LED_GREEN, OUTPUT);
  pinMode(PIN_LED_RED, OUTPUT);
  pinMode(PIN_BUZZER, OUTPUT);

  tempSensor.begin();
  setupI2S();
  calibrateBaseline();

  WiFi.begin(WIFI_SSID, WIFI_PASS);
  int attempts = 0;
  while (WiFi.status() != WL_CONNECTED && attempts < 30) {
    delay(500);
    Serial.print(".");
    attempts++;
  }
  Serial.println(WiFi.status() == WL_CONNECTED
      ? ("\nWiFi connected! IP: " + WiFi.localIP().toString())
      : "\nWiFi timed out; will retry in loop.");
}

void loop() {
  tempSensor.requestTemperatures();
  float tempC = tempSensor.getTempCByIndex(0);
  if (tempC == DEVICE_DISCONNECTED_C) {
    tempC = 25.0f;
  }
  double soundRms = computeSoundRms();

  bool isAbnormal = false;
  double confidence = 0.90;

#if EDGE_AI_MODEL_READY == 1
  mlFeatures[0] = tempC;
  mlFeatures[1] = (float)soundRms;

  signal_t signal;
  signal.total_length = EI_CLASSIFIER_DSP_INPUT_FRAME_SIZE;
  signal.get_data = &getFeatureData;

  ei_impulse_result_t result = { 0 };
  EI_IMPULSE_ERROR err = run_classifier(&signal, &result, false);
  if (err == EI_IMPULSE_OK) {
    float normalProb = result.classification[0].value;
    float abnormalProb = result.classification[1].value;
    isAbnormal = (abnormalProb > 0.65f) || (tempC > TEMP_THRESHOLD_C);
    confidence = isAbnormal ? abnormalProb : normalProb;
  } else {
    Serial.printf("[TinyML Warning] run_classifier error (%d); using safety fallback.\n", err);
    isAbnormal = (soundRms > (baselineSoundRms * 1.6)) || (tempC > TEMP_THRESHOLD_C);
  }
#else
  // Guard fallback when EDGE_AI_MODEL_READY == 0 (compiles cleanly before ML export)
  isAbnormal = (soundRms > (baselineSoundRms * 1.6)) || (tempC > TEMP_THRESHOLD_C);
  confidence = isAbnormal ? 0.94 : 0.96;
#endif

  const char* status = isAbnormal ? "ABNORMAL" : "NORMAL";
  digitalWrite(PIN_LED_GREEN, isAbnormal ? LOW : HIGH);
  digitalWrite(PIN_LED_RED, isAbnormal ? HIGH : LOW);
  digitalWrite(PIN_BUZZER, isAbnormal ? HIGH : LOW);

  Serial.printf("CSV:%.2f,%.4f,%s,%.2f\n", tempC, soundRms, status, confidence);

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
    Serial.printf("[EdgeAI Telemetry] %s -> HTTP %d\n", payload.c_str(), httpCode);
    http.end();
  } else {
    WiFi.reconnect();
  }

  delay(1000);
}
