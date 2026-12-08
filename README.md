# MotorSense AI: Real-Time Acoustic and Thermal Engine Anomaly Detection System

> **Live Project Showcase (GitHub Pages):** https://yokeshwaranarunachalam.github.io/MotorSense-AI/  
> **Repository:** https://github.com/yokeshwaranarunachalam/MotorSense-AI  
> **Author:** **YOKESHWARAN A** (Reg. No: `2117250020528`) — B.E. Computer Science and Engineering, **Rajalakshmi Institute of Technology (RIT), Chennai**

---

## 1. Project Overview & Official Objective

**MotorSense AI** is an end-to-end embedded + distributed Java telemetry platform for real-time engine condition monitoring. An **ESP32-WROOM-32D** microcontroller samples engine temperature (`DS18B20`) and acoustic vibrations (`INMP441` I2S MEMS microphone), calibrates an ambient noise baseline on boot, classifies operating state (`NORMAL` vs `ABNORMAL`), drives local status LEDs and a BC547-switched buzzer, and streams JSON telemetry over WiFi to a pure **Java 17+** backend powered by **HTTP**, **Java RMI**, **Custom Data Structures**, **JDBC/MySQL**, and an animated **Java Swing Telemetry Cockpit**.

Built strictly with standard JDK libraries and `lib/mysql-connector-j-9.1.0.jar` (zero Maven/Gradle or third-party UI frameworks).

---

## 2. System Architecture

```text
+-----------------------------------+    HTTP POST (JSON)     +-----------------------------+
|  ESP32-WROOM-32D (esp32-motor-01) | ----------------------> |     Java HTTP Gateway       |
|  INMP441 I2S + DS18B20 Temp Probe |  :8080/api/readings     |  (Validation + Auto-Retry)  |
+-----------------------------------+                         +-----------------------------+
                                                                             |
                                                                   Java RMI (Port 1099)
                                                                     MonitorService
                                                                             v
+-----------------------------------+     Java RMI (1.0 s)    +-----------------------------+
|  Java Swing Real-Time Dashboard   | <---------------------- |      Java RMI Server        |
|  50 FPS Gauges, Chart & DS Cards  |                         |  4 Custom DS + Repository   |
+-----------------------------------+                         +-----------------------------+
                                                                     |               |
                                                     JDBC (PreparedStatement)   --memory mode
                                                                     v               v
                                                            +---------------+ +--------------+
                                                            |  MySQL 8+     | | In-Memory    |
                                                            |  motorsense   | | FIFO Buffer  |
                                                            +---------------+ +--------------+
```

---

## 3. Custom Data Structures & Time Complexity (`src/motorsense/ds/`)

| Data Structure | Implementation | Key Operations & Big-O | Pipeline Role |
| :--- | :--- | :--- | :--- |
| **`CircularReadingQueue`** | Fixed `Reading[60]` ring buffer with incremental `runningTempSum` | `enqueue`: $O(1)$<br>`peekLatest`: $O(1)$<br>`getMovingAverageTemp`: $O(1)$<br>`getAllInOrder`: $O(n)$ | Sliding 60-point window for moving average and trend chart. |
| **`AlertMaxHeap`** | Resizable `Reading[]` binary max-heap (`siftUp`/`siftDown`) | `insert`: $O(\log n)$<br>`extractMax`: $O(\log n)$<br>`peekMax`: $O(1)$ | Prioritizes `"ABNORMAL"` readings by peak `temperatureC` -> `confidence` -> `id`. |
| **`AlertStack`** | Singly-linked list (`Node { data, next }`) LIFO stack | `push`: $O(1)$<br>`pop`: $O(1)$<br>`peek`: $O(1)$ | Most-recent-first alert triage via **Acknowledge Top Alert (Pop)**. |
| **`DeviceHashTable`** | Separate-chaining `Entry[16+]` buckets with `0.75` rehashing | `put`: $O(1)$ avg<br>`get`: $O(1)$ avg<br>`getAllDeviceIds`: $O(n + B)$ | Tracks latest `Reading` per `deviceId` and active node count. |

---

## 4. Hardware Wiring & GPIO Pin Map (38-Pin ESP32-WROOM-32D)

| Component | Pin / Signal | ESP32 GPIO | Electrical Notes |
| :--- | :--- | :--- | :--- |
| **DS18B20 Temp Probe** | `DATA` (`DQ`) | **GPIO 19** | Connect **4.7 kΩ pull-up resistor** between `3.3V` and `DATA`; `VCC -> 3.3V`, `GND -> GND` |
| **INMP441 I2S Mic** | `SD` (`DOUT`) | **GPIO 33** | I2S Serial Data (`VDD -> 3.3V`, `GND -> GND`, **`L/R -> GND`** for Left channel) |
| **INMP441 I2S Mic** | `WS` (`LRCLK`) | **GPIO 25** | I2S Word Select (`16 kHz`, 32-bit stereo frame, Left channel sampled) |
| **INMP441 I2S Mic** | `SCK` (`BCLK`) | **GPIO 26** | I2S Bit Clock |
| **Green Status LED** | Anode (`+`) | **GPIO 16** | Series **220 Ω resistor** to `GPIO 16`, Cathode to `GND` (`NORMAL`) |
| **Red Alert LED** | Anode (`+`) | **GPIO 17** | Series **220 Ω resistor** to `GPIO 17`, Cathode to `GND` (`ABNORMAL`) |
| **Active Buzzer** | Base Drive | **GPIO 27** | `GPIO 27` -> **1 kΩ resistor** -> `BC547` NPN (`B`), `E -> GND`, `C -> Buzzer (-)`, `Buzzer (+) -> 5V` |

### Edge Detection Rules (`esp32/motorsense_normal/motorsense_normal.ino`)
- **Startup Calibration:** 15-second baseline sampling (`MIN_RMS_BASE = 0.04f`, both LEDs `HIGH`).
- **Anomaly Condition:** `temperatureC > 34.0 °C` OR `soundRms > 4.0 * rmsBase` (`confidence = 0.94` abnormal, `0.96` normal).
- **Backup Edge AI Sketch:** [`esp32/motorsense_edge_ai_backup/motorsense_edge_ai_backup.ino`](esp32/motorsense_edge_ai_backup/motorsense_edge_ai_backup.ino).

---

## 5. Quick-Start Setup & Run Commands

### Prerequisites
- **JDK 17+** (`java -version`, `javac -version`)
- **MySQL 8.0+** (optional if using `--memory` mode)
- `lib/mysql-connector-j-9.1.0.jar` (included)

### 1. Database & Configuration Setup (Skip for `--memory` Mode)
```bash
mysql -u root -p < sql/schema.sql
cp config.properties.example config.properties
cp esp32/motorsense_normal/secrets.h.example esp32/motorsense_normal/secrets.h
```

### 2. Launch Order (Separate Terminals)
*(Use `run.bat` on Windows.)*

```bash
# Terminal 1 — Start RMI Core Server (--memory for no-MySQL demo, or omit for MySQL)
./run.sh RmiServer --memory

# Terminal 2 — Start HTTP-to-RMI Gateway (Port 8080)
./run.sh Gateway

# Terminal 3 — Launch Animated Light-Mode Swing Cockpit
./run.sh Dashboard
# (Headless verification: ./run.sh Dashboard --check)

# Terminal 4 — Optional CLI Simulator (or use Dashboard's Spacebar Demo Simulator / ESP32)
./run.sh FakeSender
```

### 3. `curl` Smoke Tests
```bash
curl -i http://localhost:8080/health

curl -i -X POST -H "Content-Type: application/json" \
  -d '{"deviceId":"esp32-motor-01","temperatureC":31.2,"soundRms":0.045,"status":"NORMAL","confidence":0.96}' \
  http://localhost:8080/api/readings
```
