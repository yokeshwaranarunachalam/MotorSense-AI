# MOTORSENSE AI

**MOTORSENSE AI — Intelligent Engine Abnormality Detection Using Temperature and Sound Analysis**  
*Author: Yokeshwaran, B.E. Computer Science and Engineering, Rajalakshmi Institute of Technology (RIT Chennai)*

---

## 1. Project Overview & Official Objective

**MOTORSENSE AI** is a real-time engine condition monitoring platform that pairs an **ESP32-WROOM-32D** sensor node with a pure **Java 17+** distributed backend and a **Light-Mode Swing Telemetry Cockpit**. Built strictly without Maven, Gradle, or external frameworks (using only the JDK and `lib/mysql-connector-j-9.1.0.jar`), the system demonstrates:
- **Distributed Systems:** HTTP-to-Java RMI ingestion (`Gateway` on port `8080` -> `RmiServer` on port `1099`) with automatic RMI reconnection on server restart.
- **Relational Persistence:** Plain JDBC via `PreparedStatement` storing and querying telemetry in **MySQL 8+**, paired with a zero-dependency `--memory` fallback mode for instant evaluation.
- **Custom Data Structures:** Four from-scratch data structures (`CircularReadingQueue`, `AlertMaxHeap`, `AlertStack`, `DeviceHashTable`) driving live analytics, peak severity tracking, and LIFO alert triage.
- **Embedded Hardware & Edge AI Readiness:** Dual ESP32 sketches supporting immediate baseline-adaptive thermal/acoustic detection (`motorsense_normal`) and optional Edge Impulse TinyML inference (`motorsense_edge_ai_backup`).

---

## 2. System Architecture

```text
+----------------------------------+     HTTP POST (JSON)     +-----------------------------+
|  ESP32-WROOM-32D (or FakeSender) | -----------------------> |     Java HTTP Gateway       |
|  DS18B20 Temp + INMP441 I2S Mic  |  :8080/api/readings      |   (Validation + Retry)      |
+----------------------------------+                          +-----------------------------+
                                                                             |
                                                                   Java RMI (Port 1099)
                                                                     MonitorService
                                                                             v
+----------------------------------+      Java RMI (1.0 s)    +-----------------------------+
|  Light-Mode Swing Cockpit        | <----------------------- |      Java RMI Server        |
|  KPIs, Java2D Chart, DS Inspector|                          |  4 Custom DS + Repository   |
+----------------------------------+                          +-----------------------------+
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

All four data structures are implemented from scratch in Java without wrapping `java.util.PriorityQueue`, `Stack`, `ArrayDeque`, or `HashMap`:

| Data Structure | Implementation | Key Operations & Big-O | Real-Time Pipeline Role |
| :--- | :--- | :--- | :--- |
| **`CircularReadingQueue`** | Fixed `Reading[60]` array ring buffer with incremental `runningTempSum` | `enqueue`: $O(1)$<br>`peekLatest`: $O(1)$<br>`getMovingAverageTemp`: $O(1)$<br>`getAllInOrder`: $O(n)$ | Maintains a sliding 60-reading window for instant moving-average calculation and chronological trend plotting. |
| **`AlertMaxHeap`** | Resizable `Reading[]` binary max-heap with manual `siftUp`/`siftDown` | `insert`: $O(\log n)$<br>`extractMax`: $O(\log n)$<br>`peekMax`: $O(1)$ | Prioritizes `"ABNORMAL"` readings by highest `temperatureC` (tie-breakers: `confidence`, then `id`) for peak-severity lookup. |
| **`AlertStack`** | Singly-linked list (`Node { data, next }`) LIFO stack | `push`: $O(1)$<br>`pop`: $O(1)$<br>`peek`: $O(1)$ | Tracks unacknowledged `"ABNORMAL"` alerts so operators acknowledge the newest alert first via **Acknowledge Top Alert (Pop)**. |
| **`DeviceHashTable`** | Separate-chaining `Entry[16+]` buckets with `0.75` load-factor rehashing | `put`: $O(1)$ avg<br>`get`: $O(1)$ avg<br>`getAllDeviceIds`: $O(n + B)$ | Maps each `deviceId` to its latest `Reading` for instant per-device status lookup and active device counting. |

---

## 4. Light-Mode Swing UI & One-Click Evaluator Mode

Evaluators cloning this repository can test the full Java RMI + Data Structures + Swing UI pipeline **with zero physical hardware**:
1. Launch `RmiServer` (`--memory` or MySQL mode) and `Dashboard`.
2. In the top toolbar of the **Light-Mode Telemetry Cockpit** (`1320 x 840`):
   - Click **`Demo Simulator: OFF`** -> switches to **`Demo Simulator: ON`** and streams `demo-rig-01` over RMI (`15` normal ticks at `68–78 °C` followed by `6` abnormal ticks at `113–122 °C`, repeating).
   - Click **`Inject Anomaly Spike`** -> immediately submits a `118.5 °C` `"ABNORMAL"` reading (`manual-test`) to trigger the `AlertMaxHeap`, `AlertStack`, chart marker, and crimson status pill.
   - Click **`Acknowledge Top Alert (Pop)`** -> pops the latest alert from `AlertStack` over RMI and logs the action in the status bar.
   - Click **`Export CSV`** -> writes the active telemetry log to `motorsense_export_<timestamp>.csv` off the UI thread.

---

## 5. Hardware Wiring & Dual ESP32 Firmware (`esp32/`)

### 38-Pin ESP32-WROOM-32D Pin Map

| Component | Pin / Signal | ESP32 GPIO | Electrical Notes |
| :--- | :--- | :--- | :--- |
| **DS18B20 Temp Probe** | DQ (Data) | **GPIO 4** | Connect **4.7 kΩ pull-up resistor** between `3.3V` and `GPIO 4` |
| **INMP441 I2S Mic** | SCK (BCLK) | **GPIO 26** | Bit Clock (`VCC -> 3.3V`, `GND -> GND`) |
| **INMP441 I2S Mic** | WS (LRCLK) | **GPIO 25** | Word Select |
| **INMP441 I2S Mic** | SD (DOUT) | **GPIO 33** | Serial Data Out; tie **`L/R` pin to `GND`** (Left channel) |
| **Green LED** | Anode (+) | **GPIO 16** | Series **220 Ω resistor** -> `NORMAL` indicator |
| **Red LED** | Anode (+) | **GPIO 17** | Series **220 Ω resistor** -> `ABNORMAL` indicator |
| **Active Buzzer** | Signal (+) | **GPIO 27** | Optional audible alarm on `ABNORMAL` |

### Dual Sketch Organization
- **Primary Firmware (Ready Now):** [`esp32/motorsense_normal/motorsense_normal.ino`](esp32/motorsense_normal/motorsense_normal.ino) — copy [`secrets.h.example`](esp32/motorsense_normal/secrets.h.example) to `esp32/motorsense_normal/secrets.h` with your WiFi credentials and PC LAN IP (`hostname -I`). Runs a 15-second baseline calibration at boot, applies adaptive thermal/acoustic thresholding (`soundRms > 1.6 * baseline` or `tempC > 110.0 °C`), prints `CSV:` serial telemetry (`tools/collect_data.py`), and posts JSON at 1 Hz to `http://<SERVER_IP>:8080/api/readings`.
- **Backup Firmware (Optional TinyML Upgrade):** [`esp32/motorsense_edge_ai_backup/motorsense_edge_ai_backup.ino`](esp32/motorsense_edge_ai_backup/motorsense_edge_ai_backup.ino) — identical hardware and HTTP contract guarded by `#define EDGE_AI_MODEL_READY 0` for dropping in an exported Edge Impulse Arduino library (see [`EDGE_IMPULSE_GUIDE.md`](EDGE_IMPULSE_GUIDE.md)).

**Arduino IDE Settings:** Board `ESP32 Dev Module` | Libraries: `OneWire`, `DallasTemperature` (plus built-in ESP32 `WiFi`, `HTTPClient`, `driver/i2s.h`).

---

## 6. Quick-Start Setup & Run Order

### Prerequisites
- **JDK 17+** (`java -version`, `javac -version`)
- **MySQL 8.0+** (optional if running `--memory` mode)
- `lib/mysql-connector-j-9.1.0.jar` (included in repository)

### Step 1: Configure MySQL & Local Properties (Skip for `--memory` Mode)
```bash
# 1. Import database schema
mysql -u root -p < sql/schema.sql

# 2. Create local config from template and set your MySQL password
cp config.properties.example config.properties
```
*(Alternatively, set `export MOTORSENSE_DB_PASSWORD="your_password"` instead of editing `db.password`.)*

### Step 2: Launch Stack in Order (4 Separate Terminals)
*(On Windows, replace `./run.sh` with `run.bat`.)*

```bash
# Terminal 1 — Start RMI Core Server (use --memory to run without MySQL)
./run.sh RmiServer --memory
# OR for persistent MySQL storage:
# ./run.sh RmiServer

# Terminal 2 — Start HTTP-to-RMI Gateway (Port 8080)
./run.sh Gateway

# Terminal 3 — Launch Light-Mode Swing Dashboard
./run.sh Dashboard
# (Headless terminal verification: ./run.sh Dashboard --check)

# Terminal 4 — Optional CLI Simulator (or use Dashboard's built-in Demo Simulator / ESP32)
./run.sh FakeSender
```

### Step 3: Copy-Paste `curl` Smoke Tests
```bash
# Health check -> HTTP 200
curl -i http://localhost:8080/health

# Valid telemetry -> HTTP 201
curl -i -X POST -H "Content-Type: application/json" \
  -d '{"deviceId":"esp32-demo","temperatureC":72.4,"soundRms":0.14,"status":"NORMAL","confidence":0.95}' \
  http://localhost:8080/api/readings

# Out-of-range temperature -> HTTP 400
curl -i -X POST -H "Content-Type: application/json" \
  -d '{"deviceId":"esp32-demo","temperatureC":500.0,"soundRms":0.14,"status":"NORMAL"}' \
  http://localhost:8080/api/readings
```

---

## 7. Honest Scope & Engineering Limitations
- **Test Rig vs. Production Machinery:** Designed and validated for safe benchtop motor rigs and controlled thermal/acoustic fault simulation; industrial high-voltage motors require galvanic isolation and ruggedized probe shielding.
- **Baseline Threshold vs. TinyML:** The primary ESP32 firmware uses a 15-second ambient-calibrated RMS multiplier (`1.6x`) and `110.0 °C` safety ceiling; loud background environments elevate the initial baseline, while Edge Impulse MFCC classification is provided as an optional upgrade in `motorsense_edge_ai_backup`.
- **Single-Host RMI Binding:** Default `config.properties` targets `localhost:1099`; cross-machine RMI deployments require updating `rmi.host` and setting `-Djava.rmi.server.hostname` on `RmiServer`.
