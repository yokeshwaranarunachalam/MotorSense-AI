# MOTORSENSE AI - Edge Impulse & TinyML Integration Guide

This guide details the complete workflow for training and deploying an on-device Edge AI classifier on the ESP32 to replace the baseline heuristic threshold rule in `motorsense_esp32.ino`.

---

## 1. Dataset Collection Workflow

Using the USB serial collector ([`tools/collect_data.py`](file:///home/yokesh/motorsense/tools/collect_data.py)), capture two balanced classes directly from the ESP32 sensor rig:

1. **Normal Class (Baseline Operation):**
   - Run the motor under nominal operating speed and load.
   - Collect 2 to 3 sessions of 60 seconds each:
     ```bash
     python3 tools/collect_data.py --port /dev/ttyUSB0 --label normal --duration 60
     ```
   - Saved files: `dataset/normal_YYYYMMDD_HHMMSS.csv`
2. **Abnormal Class (Fault Conditions):**
   - Introduce abnormal conditions (e.g., loose mechanical mounting, bearing rattle/whine, artificial thermal friction, or acoustic knock).
   - Collect 2 to 3 sessions of 60 seconds each:
     ```bash
     python3 tools/collect_data.py --port /dev/ttyUSB0 --label abnormal --duration 60
     ```
   - Saved files: `dataset/abnormal_YYYYMMDD_HHMMSS.csv`

---

## 2. Edge Impulse Studio Setup & Session-Based Split

1. **Create Project:** Sign in to [Edge Impulse](https://studio.edgeimpulse.com/) and create a new project named `MOTORSENSE-AI`.
2. **Data Acquisition Upload:**
   - Go to **Data acquisition** -> **Upload data**.
   - Select files from `~/motorsense/dataset/*.csv`.
   - Ensure the category is set to **Split automatically (80% train / 20% test)** OR manually split by entire recording sessions.
   - **CRITICAL (Prevent Data Leakage):** Never split windows from the same 60-second session across both train and test sets. Keep complete CSV session files dedicated entirely to Train or entirely to Test.

---

## 3. Impulse Design

1. **Time-Series / Audio Block:**
   - Window size: `1000 ms` (1 second).
   - Window increase: `500 ms` (50% overlap for data augmentation).
   - Frequency: `1 Hz` (telemetry feature rate) OR raw audio stream if sampling I2S directly.
2. **Processing Block (Feature Extraction):**
   - Add **Spectral Analysis** or **MFCC** (Mel-Frequency Cepstral Coefficients) for acoustic vibrations + temperature delta ($\Delta T$).
   - Click **Save Impulse** -> **Spectral features** -> **Generate features**.
   - Verify feature separation in the 3D Feature Explorer between `normal` and `abnormal` clusters.
3. **Learning Block (Classifier):**
   - Add **Classification (Keras / Neural Network)**.
   - Architecture:
     - Input layer (spectral features + temperature)
     - Dense layer: 20 neurons (ReLU)
     - Dense layer: 10 neurons (ReLU)
     - Output layer: 2 classes (`normal`, `abnormal`, Softmax)
   - Training settings: 40 Epochs, Learning Rate `0.005`.
   - Click **Start training** and aim for $\ge 90\%$ validation accuracy and low false-positive rate.

---

## 4. Exporting & Wiring into ESP32 Firmware

1. **Deployment Export:**
   - In Edge Impulse Studio, go to **Deployment**.
   - Select **Arduino Library** under "Create library".
   - Turn on **Quantized (int8)** optimization for low RAM and flash overhead.
   - Click **Build**. A `.zip` archive containing the C++ inference engine will download.
2. **Install in Arduino IDE:**
   - In Arduino IDE, click `Sketch` -> `Include Library` -> `Add .ZIP Library...` and select the downloaded archive.
3. **Wiring into `motorsense_esp32.ino`:**
   Replace the `// TODO: Replace threshold rule with Edge Impulse TinyML classifier` block with:
   ```cpp
   #include <MOTORSENSE_inferencing.h>

   // Fill signal buffer with latest sensor features
   signal_t signal;
   signal.total_length = EI_CLASSIFIER_DSP_INPUT_FRAME_SIZE;
   signal.get_data = &get_sensor_data_callback;

   ei_impulse_result_t result = { 0 };
   EI_IMPULSE_ERROR err = run_classifier(&signal, &result, false);

   if (err == EI_IMPULSE_OK) {
       float abnormal_prob = result.classification[1].value; // "abnormal" class probability
       isAbnormal = (abnormal_prob > 0.65f);
       confidence = isAbnormal ? abnormal_prob : result.classification[0].value;
       status = isAbnormal ? "ABNORMAL" : "NORMAL";
   }
   ```

---

## 5. Tensor Arena Size Fix & Memory Optimization

On standard ESP32 DevKit V1 (Xtensa LX6 with ~320 KB usable SRAM), TensorFlow Lite Micro can trigger allocation failures or crash with `Guru Meditation Error` if the tensor arena exceeds free heap.

### If Predictions Freeze or Crash at Boot:
1. Open the exported library file:
   `src/edge-impulse-sdk/classifier/ei_classifier_config.h`
2. Check `EI_CLASSIFIER_TFLITE_ARENA_SIZE`:
   ```c
   // If arena allocation fails, manually clamp or adjust:
   #define EI_CLASSIFIER_TFLITE_ARENA_SIZE  (16 * 1024) // 16 KB arena is optimal for 1D feature models
   ```
3. In `setup()` of your sketch, verify free heap:
   ```cpp
   Serial.printf("[Memory] Free Heap: %d bytes\n", ESP.getFreeHeap());
   ```

---

## 6. The 3-Hour Cutoff Rule (Laptop Inference Fallback)

If hardware debugging, I2S DMA memory constraints, or ESP32 RAM allocation consumes more than **3 hours** of on-bench troubleshooting during integration:

1. **Do NOT block the viva / demonstration.**
2. **Engage the Fallback Architecture:**
   - Keep `motorsense_esp32.ino` in its robust, calibrated baseline mode (`soundRms > 1.6 * baseline || tempC > 110.0°C`).
   - Route raw sensor metrics over HTTP to the Java backend (`/api/readings`).
   - Implement or execute the inference evaluation on the laptop (e.g., via a lightweight Python microservice or Java evaluator).
3. **Academic Presentation Strategy:**
   - Document this engineering decision honestly: *"The dual-core ESP32 was proven capable of edge feature extraction and baseline anomaly scoring. Due to tight on-chip DMA audio buffer budgets, edge-cloud split inference was evaluated as an industrial fallback architecture."*
   - Teachers and evaluators respect pragmatic systems engineering over broken on-device demos.
