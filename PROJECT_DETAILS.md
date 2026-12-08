# MOTORSENSE AI - Project Details & Technical Architecture

> [!IMPORTANT]
> **MANDATORY STANDING RULE FOR ALL ASSISTANTS & CONTRIBUTORS:**
> Whenever ANY file in `~/motorsense` is created, modified, refactored, or deleted in any turn, this file (`~/motorsense/PROJECT_DETAILS.md`) **MUST** be updated in the exact same turn to reflect the current technical architecture, contract changes, and progress. Every update must append a new timestamped log entry in the [Changelog](#changelog) section at the bottom of this file. Never leave this document out of sync with the physical workspace.

---

## 1. Project Overview & Hard Constraints

- **Project Title:** MOTORSENSE AI - Intelligent Engine Abnormality Detection Using Temperature and Sound Analysis
- **Author & Academic Affiliation:** Yokeshwaran, B.E. Computer Science and Engineering, Rajalakshmi Institute of Technology (RIT Chennai)
- **Primary Goal:** Real-time motor and engine condition monitoring at the edge using an ESP32 microcontroller, streaming sensor metrics and local ML inference classifications over WiFi to a modular Java backend powered by Java RMI, persistent MySQL/JDBC storage, and an administrative Swing desktop dashboard.
- **Academic & Architectural Hard Constraints:**
  1. **Strict Core Java:** Plain Java 17+ using direct `javac` compilation only. **No build tools** (no Maven, Gradle, or Ant).
  2. **External Dependencies:** Only the standard JDK runtime and the official MySQL Connector/J driver JAR (`lib/mysql-connector-j-9.1.0.jar`).
  3. **Mandatory Communication Standards:**
     - ESP32 to Gateway: HTTP `POST` transmitting standard JSON payloads.
     - HTTP Gateway to Core Server: Java Remote Method Invocation (RMI) over standard RMI Registry (port 1099) with automatic reconnection.
     - Storage Engine: Plain JDBC using `PreparedStatement` exclusively (strict zero SQL injection policy; no ORMs or frameworks).
     - Core Server to Admin Dashboard: Java RMI pulling live statistics and tabular records.
  4. **Security:** No plaintext credentials committed to version control. Passwords must be read from local `config.properties` or environment variables (`MOTORSENSE_DB_PASSWORD`).
  5. **Resilience & Fallback:** Dual-mode repository architecture allowing instant zero-dependency testing using `--memory` in-memory FIFO buffers when a live MySQL instance is unavailable, and seamless switching to production `JdbcReadingRepository` when MySQL is active.

---

## 2. System Architecture & Verified Code Contracts

```text
+-------------------+        HTTP POST JSON        +------------------------+
|    ESP32 Node     | ---------------------------> |   Java HTTP Gateway    |
| (DS18B20+INMP441) |    http://<host>:8080/       |      (Port 8080)       |
+-------------------+       /api/readings          +------------------------+
                                                               |
                                                          Java RMI
                                                        (Port 1099)
                                                     MotorSenseService
                                                  (Auto-Reconnect on Fail)
                                                               v
+-------------------+         Java RMI             +------------------------+
|  Swing Dashboard  | <--------------------------- |    Java RMI Server     |
| (Live GUI Table)  |    poll every 2 seconds      |      (Port 1099)       |
+-------------------+                              +------------------------+
                                                               |
                                                           Java JDBC
                                                     (PreparedStatement)
                                                               v
                                                   +------------------------+
                                                   |      MySQL Server      |
                                                   |      (Port 3306)       |
                                                   |  Database: motorsense  |
                                                   +------------------------+
```

### 2.1 HTTP & API Gateway Contract (`Gateway.java`)
- **Base Host:** `0.0.0.0` (configurable via `gateway.port`, default: `8080`)
- **Health Check:** `GET /health` -> `200 OK` `{"ok":true,"status":"ok"}`
- **Ingestion Route:** `POST /api/readings`
- **Headers:** `Content-Type: application/json`
- **JSON Success Response (HTTP 201 Created):**
  ```json
  {"ok":true,"id":49,"status":"saved","deviceId":"esp32-01"}
  ```
- **Client Error Response (HTTP 400 Bad Request):**
  ```json
  {"ok":false,"error":"Invalid temperatureC: 500.00 (must be between -40.0 and 200.0 C)"}
  ```
- **Upstream Error Response (HTTP 502 Bad Gateway):**
  ```json
  {"ok":false,"error":"RMI service unavailable"}
  ```

### 2.2 Strict Input Validation Rules (`MonitorServiceImpl.java` & `Gateway.java`)
1. `deviceId`: Non-empty string.
2. `temperatureC`: Finite double strictly within `-40.0` to `200.0` °C.
3. `soundRms`: Finite, non-negative double ($\ge 0.0$).
4. `status`: Normalized string, strictly `"NORMAL"` or `"ABNORMAL"`.
5. `confidence`: Finite double strictly within `0.0` to `1.0` (or `NaN` default to `1.0`).

### 2.3 RMI Auto-Reconnect Architecture
- `Gateway.java` maintains a cached `MonitorService` remote reference.
- Upon detecting a `RemoteException` or connection drop, `Gateway.java` clears the cached stub and performs a single immediate `Naming.lookup(...)` / registry retry before failing.
- **Fault-Tolerance Guarantee:** If `RmiServer` crashes or restarts, `Gateway` recovers on the very next incoming packet without requiring an operator or process restart.

### 2.4 Relational Database Schema (`sql/schema.sql`)
- **Database:** `motorsense`
- **Table:** `readings`
```sql
CREATE TABLE IF NOT EXISTS readings (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    device_id VARCHAR(64) NOT NULL,
    temperature_c DOUBLE NOT NULL,
    sound_rms DOUBLE NOT NULL,
    status VARCHAR(16) NOT NULL,
    confidence DOUBLE NOT NULL,
    recorded_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_recorded_at (recorded_at),
    INDEX idx_device_status (device_id, status)
);
```

### 2.5 Java RMI Contract (`motorsense.MonitorService`)
Remote interface bound to `"MotorSenseService"` on port `1099`:
- **Ingestion & Persistence:**
  - `Reading submitReading(Reading reading) throws RemoteException`
  - `List<Reading> getRecentReadings(int limit) throws RemoteException`
  - `long getTotalCount() throws RemoteException`
  - `long getAbnormalCount() throws RemoteException`
- **Real-Time Data Structure Analytics:**
  - `double getMovingAverageTemp() throws RemoteException`
  - `int getQueueSize() throws RemoteException`
  - `int getQueueCapacity() throws RemoteException`
  - `Reading getTopCriticalAlert() throws RemoteException`
  - `int getCriticalAlertCount() throws RemoteException`
  - `int getUnacknowledgedAlertCount() throws RemoteException`
  - `Reading acknowledgeLatestAlert() throws RemoteException`
  - `int getActiveDeviceCount() throws RemoteException`
  - `Reading getLatestByDevice(String deviceId) throws RemoteException`

### 2.6 Custom Data Structures Architecture (`src/motorsense/ds/`)
All four data structures are implemented from scratch in `motorsense.ds` without wrapping `java.util` collection structures (`PriorityQueue`, `Stack`, `ArrayDeque`, `HashMap`). On startup, `MonitorServiceImpl` warm-starts all four structures from the latest 60 historical repository readings in chronological order.

| Data Structure | Internal Representation | Thread-Safe Operations & Time Complexity | Space Complexity | Pipeline Role |
| :--- | :--- | :--- | :--- | :--- |
| **`CircularReadingQueue`** | Fixed `Reading[60]` ring buffer (`head`, `tail`, `count`, `runningTempSum`) | `enqueue(r)`: $O(1)$<br>`peekLatest()`: $O(1)$<br>`getMovingAverageTemp()`: $O(1)$<br>`size()`, `capacity()`: $O(1)$<br>`getAllInOrder()`: $O(n)$ | $O(C)$ ($C = 60$) | Maintains sliding 60-reading window and incremental temperature sum for instant moving averages & time-series history. |
| **`AlertMaxHeap`** | Resizable `Reading[]` binary max-heap with manual `siftUp` / `siftDown` | `insert(r)`: $O(\log n)$<br>`extractMax()`: $O(\log n)$<br>`peekMax()`: $O(1)$<br>`size()`, `isEmpty()`: $O(1)$ | $O(n)$ | Prioritizes `"ABNORMAL"` readings by highest `temperatureC` (tie-breakers: `confidence`, then `id`) for instant peak severity lookup. |
| **`AlertStack`** | Singly-linked list (`Node { data, next }`, `top`, `size`) | `push(r)`: $O(1)$<br>`pop()`: $O(1)$<br>`peek()`: $O(1)$<br>`size()`, `isEmpty()`: $O(1)$ | $O(n)$ | Provides LIFO most-recent-first alert triage so operators acknowledge the newest `"ABNORMAL"` alert first. |
| **`DeviceHashTable`** | Separate-chaining `Entry[16+]` buckets with rolling hash & 0.75 rehash | `put(deviceId, r)`: $O(1)$ avg<br>`get(deviceId)`: $O(1)$ avg<br>`size()`: $O(1)$<br>`getAllDeviceIds()`: $O(n + B)$ | $O(n + B)$ | Maps each `deviceId` to its latest `Reading` for instant per-device health lookup and active device counting. |

### 2.7 Light-Mode UI & Evaluator Experience Architecture (`Dashboard.java`)
- **Self-Contained Pure-Java Stack:** `Dashboard.java` contains all custom `Graphics2D` components (`RoundedCardPanel`, `PillBadge`, `RadialThermalGauge`, `AcousticMeterAndRingPanel`, `InteractiveTrendChartPanel`, `SegmentedRingBufferBar`, `SeverityProgressBar`, `FlatHeaderRenderer`, `StatusPillCellRenderer`, `HighContrastButton`, `HighContrastToggleButton`) using strictly JDK `javax.swing.*`, `java.awt.*`, and `java.awt.geom.*`.
- **High-Contrast Light-Mode Palette:** `#F1F5F9` canvas, `#FFFFFF` rounded cards (`1px #CBD5E1` border), `#0F172A` headings/KPIs, `#64748B` secondary text, `#059669` emerald (`NORMAL` / `RMI CONNECTED`), `#DC2626` crimson (`ABNORMAL` / `110.0 °C` threshold), `#D97706` amber (`NO NEW DATA`), and `#2563EB` royal-blue telemetry curve & active controls.
- **Window, Animation & Concurrency:** `1360x860` (`minimumSize 1240x780`), 50 FPS (`20 ms`) `javax.swing.Timer` driving smooth needle/equalizer/ring interpolation, and `ScheduledExecutorService` polling RMI every `1000 ms` off the EDT with automatic silent reconnection.
- **Top Header, Keyboard Shortcuts & Toast Bar:**
  - Live RMI connection pill, `Demo Simulator: ON/OFF [Space]`, `Inject Anomaly Spike [A]`, and `Export CSV [E]` with tooltips, hover states, global `InputMap`/`ActionMap` bindings (`SPACE`, `A`, `P`, `E`), and a 4.5s footer toast pill (`footerToastPill`).
- **KPI Row & Custom `Graphics2D` Visualizations:**
  - **Card 1:** System Health Status (`NORMAL`, `ABNORMAL`, `UNKNOWN`, `NO NEW DATA` if `>10s`, `NO CONNECTION`) + packet timestamp.
  - **Card 2:** `RadialThermalGauge` (`240°` arc `20–140 °C`, green/amber/red zones, `110.0 °C` threshold tick, animated needle, centered digital readout, delta vs 60-pt avg).
  - **Card 3:** `AcousticMeterAndRingPanel` (animated 10-bar acoustic RMS equalizer with dashed `0.45` threshold marker + circular `Model Confidence (%)` progress ring).
  - **Card 4:** Session Telemetry Counts (`Total`, `Normal`, `Abnormal`, and `Anomaly Rate %`).
- **Split Analytics Workspace (62% / 38%):**
  - **Left:** `InteractiveTrendChartPanel` (anti-aliased `Path2D`, vertical `GradientPaint` shading, dashed `110.0 °C` line, green/red dots, mouse-hover crosshair tooltip showing timestamp, device, temp, RMS, status, and confidence).
  - **Right:** `GridBagLayout` Data Structures Inspector (fixes vertical clipping in `Alert Stack` so `Pending`, `Top Alert`, and `Acknowledge Top Alert (Pop) [P]` render cleanly): **Circular Queue** (`SegmentedRingBufferBar`), **Max-Heap** (`SeverityProgressBar` + peak badge), **Alert Stack** (crimson/slate pop button), and **Device Hash Table** (node badge + `LIVE SENSOR` / `DEMO / SIM` source pill).
- **Bottom Telemetry Table:** 25-row `JTable` (`34px` rows, `36px` `FlatHeaderRenderer`, alternating `#FFFFFF`/`#F8FAFC` rows, right-aligned numbers, `StatusPillCellRenderer` badges).

---

## 3. Hardware Bill of Materials (BOM) & Pin Map

### 3.1 Hardware Components
1. **ESP32 DevKit V1 (30-pin or 38-pin):** Dual-core Tensilica Xtensa 32-bit LX6 running at 240 MHz, integrated 802.11 b/g/n WiFi.
2. **DS18B20 Digital Temperature Sensor:** Waterproof probe configuration using 1-Wire protocol. Requires a **4.7 kΩ pull-up resistor** between VDD (+3.3V) and Data (DQ).
3. **INMP441 Omnidirectional Microphone Module:** High-precision I2S digital output MEMS microphone with integrated ADC and 24-bit I2S data stream.
4. **Visual & Auditory Indicators:**
   - Green LED: Indicates safe running status (`NORMAL`). Connected in series with a 220 Ω current-limiting resistor.
   - Red LED: Indicates alert/hazard state (`ABNORMAL`). Connected in series with a 220 Ω current-limiting resistor.
   - 5V/3.3V Active Buzzer: Audible alarm for abnormality detection. Connected via GPIO 27.

### 3.2 Pin Mapping Table

| Component | Pin Function | ESP32 GPIO | Electrical Connection & Notes |
| :--- | :--- | :--- | :--- |
| **DS18B20** | DQ (Data) | **GPIO 19** | Pull-up 4.7 kΩ to 3.3V power rail (moved from P4 to isolated P19) |
| **DS18B20** | VDD | 3.3V | External regulated 3.3V |
| **DS18B20** | GND | GND | Common ground rail |
| **INMP441** | SCK (BCLK) | **GPIO 26** | I2S Bit Clock Line |
| **INMP441** | WS (LRCLK) | **GPIO 25** | I2S Word Select Line |
| **INMP441** | SD (DIN/DOUT) | **GPIO 33** | I2S Serial Data Out Line |
| **INMP441** | L/R | GND | Tied to GND for Left Channel audio |
| **INMP441** | VDD / GND | 3.3V / GND | Power supply rails |
| **Green LED** | Anode (+) | **GPIO 16** | 220 Ω resistor to GPIO 16, Cathode to GND |
| **Red LED** | Anode (+) | **GPIO 17** | 220 Ω resistor to GPIO 17, Cathode to GND |
| **Buzzer** | Base Drive | **GPIO 27** | `GPIO 27` -> `1 kΩ` -> `BC547` NPN (`B`), `E -> GND`, `C -> Buzzer (-)`, `Buzzer (+) -> 5V` |

---

## 4. Dual ESP32 Firmware Specification (`esp32/`)

- **Target Hardware:** 38-pin ESP32-WROOM-32D (`ESP32 Dev Module`), `DS18B20` on `GPIO 19` (`4.7 kΩ` pull-up), `INMP441` on `GPIO 26/25/33` (`L/R = GND`), Green LED `GPIO 16`, Red LED `GPIO 17`, Active Buzzer `GPIO 27` (`BC547` NPN driver).
- **Primary Firmware (Ready Now):** `esp32/motorsense_normal/motorsense_normal.ino`
  - Reads `SECRET_WIFI_SSID`, `SECRET_WIFI_PASS`, and `SECRET_SERVER_IP` from git-ignored `secrets.h` (template in `secrets.h.example`), `SERVER_PORT = 8080`.
  - 15-second acoustic baseline calibration at boot (`calibrateBaseline()`, `MIN_RMS_BASE = 0.04f`), `I2S_CHANNEL_FMT_RIGHT_LEFT`, 10-bit DS18B20 resolution + `lastValidTemp` holdover.
  - Deterministic classification (`soundRms > 4.0f * rmsBase` OR `tempC > 34.0f`), `CSV:temperatureC,soundRms,status,confidence` serial stream, and 1 Hz HTTP POST to `/api/readings`.
- **Backup Firmware (Optional TinyML Upgrade):** `esp32/motorsense_edge_ai_backup/motorsense_edge_ai_backup.ino`
  - Identical hardware wiring and HTTP JSON contract, guarded by `#define EDGE_AI_MODEL_READY 0` so evaluators can enable an exported Edge Impulse library (`run_classifier(...)`) cleanly while still compiling cleanly out of the box before ML export.

---

## 5. File Inventory & Responsibility Map

```text
~/motorsense/                  (~2.8 MB source tree / ~3.0 MB with out/)
├── .dockerignore              # Excludes .git, out, dataset, esp32, secrets from Docker build context
├── .gitignore                 # Excludes out/, bin/, *.class, *.tar.gz, *.zip, config.properties, secrets.h, IDE files
├── Dockerfile                 # Multi-stage JDK 17 build + JRE 17 runtime for Dockerized server & client
├── docker-start.sh            # Launches motorsense-server (RmiServer+Gateway) & motorsense-client (FakeSender) with --restart unless-stopped
├── index.html                 # 1:1 Light-Mode Web Telemetry Cockpit (connects live to Gateway /api/dashboard with browser DS fallback)
├── motorsense_circuit.html    # Standalone high-res SVG circuit schematic & PNG export tool
├── config.properties          # Local credentials (git-ignored)
├── config.properties.example  # Safe GitHub configuration template (placeholder password)
├── EDGE_IMPULSE_GUIDE.md      # Step-by-step TinyML guide: dataset upload, impulse design, arena fix & fallback
├── esp32/
│   ├── motorsense_normal/
│   │   ├── motorsense_normal.ino       # Primary ESP32-WROOM-32D firmware (Ready Now)
│   │   ├── secrets.h                   # Local WiFi & LAN IP (git-ignored)
│   │   └── secrets.h.example           # Safe WiFi/IP template for GitHub
│   └── motorsense_edge_ai_backup/
│       └── motorsense_edge_ai_backup.ino # Backup TinyML firmware with EDGE_AI_MODEL_READY guard
├── lib/
│   └── mysql-connector-j-9.1.0.jar # Official MySQL JDBC Type-4 driver (~2.5 MB; bloat archives removed)
├── out/                       # Compiled Java bytecode (.class files generated by run.sh / run.bat)
├── PROJECT_DETAILS.md         # Master living documentation, architectural records, demo scripts & changelog
├── README.md                  # Complete operator guide, prerequisites, setup, curl tests, and limitations
├── run.bat                    # Windows launcher (builds out/ and executes simple/full class name)
├── run.sh                     # POSIX bash launcher (builds out/ and executes simple/full class name)
├── sql/
│   └── schema.sql             # MySQL DDL creating database `motorsense` and table `readings`
├── src/
│   └── motorsense/
│       ├── Config.java               # Loads config.properties with fallback defaults and env overrides
│       ├── Dashboard.java            # Swing desktop GUI client with live RMI polling, cards & table
│       ├── FakeSender.java           # Simulator client sending HTTP POST readings (1/sec) for tests
│       ├── Gateway.java              # Java HttpServer routing HTTP POST to Java RMI with auto-reconnect
│       ├── JdbcReadingRepository.java# Production MySQL persistence implementation using PreparedStatement
│       ├── MemoryReadingRepository.java# Thread-safe in-memory FIFO repository used under --memory flag
│       ├── MonitorService.java       # Java RMI Remote interface defining remote & DS analytics methods
│       ├── MonitorServiceImpl.java   # UnicastRemoteObject with validation, warm-start & 4 custom DS engines
│       ├── Reading.java              # Serializable POJO entity representing sensor reading over RMI
│       ├── ReadingRepository.java    # Storage abstraction interface enabling zero-code repo swapping
│       ├── RmiServer.java            # Core server hosting RMI registry and database repository
│       ├── ds/
│       │   ├── AlertMaxHeap.java         # From-scratch array binary max-heap prioritizing severe alerts
│       │   ├── AlertStack.java           # From-scratch singly-linked LIFO stack for alert acknowledgment
│       │   ├── CircularReadingQueue.java # From-scratch 60-slot ring buffer with O(1) moving average
│       │   └── DeviceHashTable.java      # From-scratch separate-chaining hash table for device tracking
│       └── ui/
│           ├── StatusPill.java           # Anti-aliased rounded semantic badge component
│           ├── StatusPillCellRenderer.java# JTable renderer drawing semantic status pills
│           ├── TemperatureChartPanel.java# Java2D time-series trend chart (20-140C + 110C threshold)
│           └── Theme.java                # Light-mode color palette, typography, and card/button helpers
└── tools/
    └── collect_data.py        # Python serial logger streaming CSV telemetry to dataset/<label>_<ts>.csv
```

---

## 6. 5-Minute Live Evaluation Demo Script

Follow this exact sequence during your teacher or viva demonstration:

1. **Step 1: Architectural Walkthrough (1 Minute):**
   - Explain the 3-tier decoupling: Edge node (ESP32) -> Ingestion boundary (`Gateway` port 8080) -> Distributed compute (`RmiServer` port 1099) -> Storage (`MySQL` / `JdbcReadingRepository`) -> Admin visualization (`Dashboard` Swing GUI).
   - Point out academic compliance: Plain Java 17+, zero build tools (direct `javac`), parameterized `PreparedStatement` preventing SQL injection, and dual-mode fallback (`--memory`).
2. **Step 2: 4-Terminal Cold Launch (1 Minute):**
   - Terminal 1: `./run.sh RmiServer` (shows MySQL JDBC connection established and RMI Registry bound).
   - Terminal 2: `./run.sh Gateway` (shows HTTP server listening on 8080 forwarding to RMI).
   - Terminal 3: `./run.sh Dashboard` (opens Swing GUI with 3 cards: Total Readings, Abnormal, and RMI Connected).
   - Terminal 4: `./run.sh FakeSender` (begins transmitting 1 reading/second).
3. **Step 3: Normal-to-Abnormal Visual State Transition (1 Minute):**
   - Point to the Swing Dashboard: every 4th packet transitions from `NORMAL` (white row) to `ABNORMAL` (highlighted in soft red).
   - Point to the summary cards: Total counter increments every second; Abnormal counter increments accurately.
4. **Step 4: Live Relational Database Proof (1 Minute):**
   - Open a 5th terminal and run:
     ```bash
     mysql -u projectuser -p -e "SELECT id, device_id, temperature_c, sound_rms, status, recorded_at FROM motorsense.readings ORDER BY id DESC LIMIT 5;"
     ```
   - Show that records appearing on the Swing table match the exact rows and timestamps in MySQL.
5. **Step 5: Fault-Tolerance & Auto-Reconnect Demo (1 Minute):**
   - In Terminal 1, press `Ctrl+C` to kill `RmiServer`.
   - Point to Dashboard: status turns red (`RMI Disconnected`).
   - Run a `curl` to Gateway: returns clean `HTTP 502` `{"ok":false,"error":"RMI service unavailable"}`.
   - Restart `RmiServer` in Terminal 1 (`./run.sh RmiServer`).
   - Observe Gateway and Dashboard: both recover automatically **without restarting Gateway or Dashboard**.

---

## 7. Tomorrow's Hardware & Edge Impulse Checklist

When assembling and flashing the physical hardware:

1. **Hardware Verification:**
   - [ ] Verify DS18B20 pinout (VDD = 3.3V, GND = GND, DQ = GPIO 4).
   - [ ] Confirm **4.7 kΩ pull-up resistor** is securely placed between 3.3V and GPIO 4.
   - [ ] Verify INMP441 wiring: `SCK -> GPIO 26`, `WS -> GPIO 25`, `SD -> GPIO 33`, `L/R -> GND`, `VDD -> 3.3V`.
   - [ ] Check Green LED (GPIO 16) and Red LED (GPIO 17) series resistors (220 Ω).
   - [ ] Connect Active Buzzer to GPIO 27.
2. **Firmware Prep:**
   - [ ] In Arduino IDE, install `OneWire` and `DallasTemperature` libraries.
   - [ ] Select Board: `ESP32 Dev Module`.
   - [ ] Verify `WIFI_SSID` and `WIFI_PASS` match your local WiFi network.
   - [ ] Confirm `SERVER_IP` in `.ino` matches your laptop's current WiFi IP (run `hostname -I`).
3. **First Power-On & Serial Monitor:**
   - [ ] Open Serial Monitor at `115200 baud`.
   - [ ] Observe 15-second acoustic baseline calibration (both LEDs ON).
   - [ ] Confirm WiFi connection and initial HTTP 201 telemetry posts appearing in Terminal 2 (`Gateway`).
4. **Dataset Collection with `tools/collect_data.py`:**
   - [ ] Record 60s normal baseline: `python3 tools/collect_data.py --port /dev/ttyUSB0 --label normal --duration 60`.
   - [ ] Record 60s abnormal motor run: `python3 tools/collect_data.py --port /dev/ttyUSB0 --label abnormal --duration 60`.
5. **Edge Impulse Training & Deployment:**
   - [ ] Upload CSVs to Edge Impulse Studio (keeping entire sessions grouped).
   - [ ] Generate 1D Spectral / MFCC features and train 2-class Neural Network.
   - [ ] Export Arduino C++ library, drop into `motorsense_esp32.ino`, and verify free heap.

---

## 8. Implementation Progress Tracker

| Milestone / Component | Planned Scope | Current Status | Verification Notes |
| :--- | :--- | :--- | :--- |
| **Part 0: Project Setup** | Folder hierarchy, libraries, scripts | **COMPLETE** | Clean-room `./run.sh` build from scratch verified. |
| **Part 1: Data Contracts** | `Reading`, `MonitorService`, SQL schema | **COMPLETE** | Fully aligned across Java, SQL, and ESP32 JSON. |
| **Part 2: Storage Layer** | `ReadingRepository`, MySQL & Memory repos | **COMPLETE** | Both `JdbcReadingRepository` and `MemoryReadingRepository` verified. |
| **Part 3: Core RMI Server** | `MonitorServiceImpl`, `RmiServer` | **COMPLETE** | RMI Registry port 1099 verified; strict validation implemented. |
| **Part 4: HTTP Gateway** | Embedded HTTP server, JSON parser | **COMPLETE** | Port 8080 active; HTTP 400/502 handling and RMI auto-reconnect verified. |
| **Part 5: Admin Dashboard** | Swing GUI with live 2s RMI polling | **COMPLETE** | Live RMI verification via `--check` passed; Swing UI tested. |
| **Part 6: Testing Tools** | `FakeSender` simulating normal/abnormal | **COMPLETE** | Verified 1 req/sec posting to Gateway with 201 response. |
| **Part 7: ESP32 Firmware** | DS18B20 + INMP441 + LEDs + Buzzer + HTTP | **COMPLETE** | Sketch aligned with 15s calibration, LAN IP, and CSV serial output. |
| **Part 8: Live MySQL Setup** | Local MySQL service, schema import, live test | **COMPLETE** | `schema.sql` imported into `motorsense`, live persistence confirmed. |
| **Part 9: Resilience & Auto-Reconnect** | Auto-reconnect on server restart, validation | **COMPLETE** | Verified with automated curl tests across 400, 502, and 201 recovery. |
| **Part 10: Final Deployment & Docs** | `run.sh` clean-room build, README, Demo script | **COMPLETE** | Verified cold-start compilation, demo script, and complete living record. |
| **Part 11: Edge AI Pipeline & Tools** | Serial logger, Edge Impulse guide, fallback | **COMPLETE** | `tools/collect_data.py` created; `EDGE_IMPULSE_GUIDE.md` authored. |
| **Part 12 (Step 1/3): Custom Data Structures** | 4 from-scratch DS + RMI wiring + warm-start | **COMPLETE** | `CircularReadingQueue`, `AlertMaxHeap`, `AlertStack`, `DeviceHashTable` wired & verified end-to-end. |
| **Part 13 (Step 2/3): Light-Mode Dashboard** | Enterprise Swing cockpit + chart + DS inspector | **COMPLETE** | `src/motorsense/ui/*` + `Dashboard.java` upgraded; clean compile & `--check` passed. |
| **Part 14 (Step 3/3): UI Polish & End-to-End QA** | +2–3pt typography, Linux contrast, full QA suite | **COMPLETE** | High-contrast buttons, flat table header, HTTP 201/400/502, DS, CSV & reconnect verified. |
| **Part 15 (Step 3/3): GitHub Release & Hygiene** | `.gitignore`, `config.properties.example`, dual ESP32, README | **COMPLETE** | Repo pruned to `3.0 MB` (`2.8 MB` excl. `out/`); clean-room build & `--check` passed. |

---

## 9. Changelog

- **2026-11-30 19:15:00 IST:**
  - Initialized comprehensive architectural master documentation (`PROJECT_DETAILS.md`).
  - Audited all workspace contracts across Java (`Gateway.java`, `Reading.java`, `JdbcReadingRepository.java`), SQL (`schema.sql`), and ESP32 firmware (`motorsense_esp32.ino`). Confirmed 100% contract parity across endpoints, JSON keys, and GPIO pins.
  - Verified `config.properties` contains `YOUR_PASSWORD_HERE` placeholder and does not leak credentials.
  - Inspected MySQL local service status; documented exact import command for MySQL database activation.
- **2026-11-30 19:20:00 IST:**
  - **Live MySQL Schema Sync:** Imported `sql/schema.sql` into local MySQL database `motorsense` under user `projectuser`. Table `readings` verified with columns `id`, `device_id`, `temperature_c`, `sound_rms`, `status`, `confidence`, `recorded_at`.
  - **Workspace Cleanup:** Safely removed temporary root scratch clutter (`TestConnection.java` and `TestConnection.class`).
  - **Config Update:** Populated `config.properties` with active `projectuser` credentials (no plaintext secrets exposed in documentation/chat).
  - **Clean Rebuild:** Recompiled all Java sources via `javac -encoding UTF-8 -cp "lib/*" -d out src/motorsense/*.java`.
  - **End-to-End Live Integration Verification:**
    - Launched `motorsense.RmiServer` without `--memory` flag (connected to MySQL via `JdbcReadingRepository`).
    - Launched `motorsense.Gateway` on port 8080.
    - Executed `motorsense.FakeSender` generating 5 sequential readings (4 `NORMAL`, 1 `ABNORMAL`).
    - Verified all 5 requests received `HTTP 201 Created` with generated MySQL IDs.
    - Queried MySQL table `motorsense.readings` directly: confirmed exact 5 rows persisted with accurate timestamps.
    - Executed `motorsense.Dashboard --check`: verified RMI retrieval of `Total=5, Abnormal=1` directly from MySQL.
  - Updated Progress Tracker marking **Part 8: Live MySQL Setup** as **COMPLETE**.
- **2026-11-30 19:24:00 IST:**
  - **Backend Hardening & Resilience:**
    - Hardened `MonitorServiceImpl.java` with strict boundary validation (finite `temperatureC` between `-40.0` and `200.0` °C, finite non-negative `soundRms`, normalized status, and `confidence` between `0.0` and `1.0`).
    - Hardened `Gateway.java` with structured error handling mapping errors to clean JSON responses (`{"ok":false,"error":"..."}`).
    - Implemented automatic RMI stub eviction and single-retry re-lookup on connection loss, allowing `RmiServer` restarts to recover seamlessly with zero Gateway restarts.
  - **ESP32 Firmware Finalization:**
    - Updated `esp32/motorsense_esp32/motorsense_esp32.ino` with top constants `WIFI_SSID`, `WIFI_PASS`, `SERVER_IP` (configured to detected host LAN IP `10.75.17.191`), and `SERVER_PORT` (`8080`).
    - Integrated 15-second acoustic baseline calibration (`calibrateBaseline()`) during boot.
    - Embedded dynamic abnormality logic: `soundRms > (baselineSoundRms * 1.6)` OR `tempC > 110.0°C`.
    - Maintained exact pin map: DS18B20 on GPIO 4, INMP441 on GPIO 26, 25, 33, Green LED on GPIO 16, Red LED on GPIO 17, Buzzer on GPIO 27.
  - **Automated Test Suite Verified:**
    - Missing required temperature field -> HTTP `400 Bad Request`.
    - Out-of-range temperature (`500.0` °C) -> HTTP `400 Bad Request`.
    - Out-of-range confidence (`1.5`) -> HTTP `400 Bad Request`.
    - Killed `RmiServer` -> Gateway returned HTTP `502 Bad Gateway`.
    - Restarted `RmiServer` -> Gateway auto-reconnected on next request, returning HTTP `201 Created` with zero Gateway intervention.
- **2026-11-30 19:28:00 IST:**
  - **Final Deployment & Launcher Modernization (Part 10):**
    - Updated `run.sh` and `run.bat` to support both simple and fully-qualified class names (e.g., `./run.sh RmiServer` and `./run.sh motorsense.RmiServer`), automatic `out/` compilation, and forwarded arguments.
    - Added comprehensive interactive usage help when called with no arguments.
    - Performed clean-room build test: deleted `out/` completely; confirmed `./run.sh RmiServer --memory` compiles from cold start with zero warnings and runs cleanly.
    - Updated `README.md` with complete architectural guide, prerequisites, step-by-step setup, 4-terminal startup order, copy-paste curl tests, and honest engineering limitations.
    - Updated `PROJECT_DETAILS.md` with complete responsibility map, 5-Minute Evaluation Demo Script, Tomorrow's Hardware Checklist, and marked Parts 0–10 as COMPLETE.
- **2026-11-30 19:35:00 IST:**
  - **Part 11: Edge AI Pipeline & Serial Collection:**
    - Authored `tools/collect_data.py` serial logger supporting auto-detected ports, configurable baud rates, class labeling (`normal`/`abnormal`), session duration, range clipping warnings, and Edge Impulse-compatible CSV formatting.
    - Updated `esp32/motorsense_esp32/motorsense_esp32.ino` with `#define DATA_COLLECTION_MODE` toggle and `CSV:tempC,soundRms,status,confidence` serial output stream.
    - Authored `EDGE_IMPULSE_GUIDE.md` detailing session-based data splits, MFCC feature extraction, Arduino C++ deployment wiring, `EI_CLASSIFIER_TFLITE_ARENA_SIZE` heap optimization, and the 3-hour cutoff rule for laptop inference fallback.
    - Updated Progress Tracker marking **Part 11: Edge AI Pipeline & Tools** as **COMPLETE**.
- **2026-12-02 20:40:00 IST:**
  - **Step 1 of 3 — Custom From-Scratch Data Structures & RMI Integration:**
    - Created `src/motorsense/ds/CircularReadingQueue.java` (fixed capacity 60 ring buffer with $O(1)$ `enqueue`, `peekLatest`, and incremental `getMovingAverageTemp`).
    - Created `src/motorsense/ds/AlertMaxHeap.java` (array-based binary max-heap with manual `siftUp`/`siftDown` prioritizing highest `temperatureC`, then `confidence`, then `id`).
    - Created `src/motorsense/ds/AlertStack.java` (singly-linked-list LIFO stack for most-recent-first alert triage).
    - Created `src/motorsense/ds/DeviceHashTable.java` (separate-chaining hash table with 16 initial buckets and automatic rehashing mapping `deviceId` -> latest `Reading`).
    - Updated `src/motorsense/MonitorService.java` and `src/motorsense/MonitorServiceImpl.java` to instantiate all 4 structures, warm-start from `repository.findRecent(60)` chronologically, update all structures on `submitReading`, and expose 9 new RMI analytics/triage methods.
    - Updated `run.sh` and `run.bat` to compile both `src/motorsense/*.java` and `src/motorsense/ds/*.java`.
    - Verified clean-room build (`rm -rf out`), `Dashboard --check`, and end-to-end RMI tests in `--memory` mode (`72.0`, `119.5`, `74.0`, `112.0` °C sequence confirming `movingAverageTemp=94.375`, `AlertMaxHeap.peekMax=119.50`, LIFO `AlertStack` pop order `112.00` -> `119.50`, and `DeviceHashTable` lookup).
- **2026-12-02 20:46:00 IST:**
  - **Step 2 of 3 — Light-Mode Enterprise Telemetry Cockpit (`Dashboard.java` & `src/motorsense/ui/`):**
    - Created `src/motorsense/ui/Theme.java` (exact `#F4F6F9`/`#FFFFFF`/`#2563EB` light-mode palette, semantic pill colors, typography, and component helpers).
    - Created `src/motorsense/ui/StatusPill.java` and `src/motorsense/ui/StatusPillCellRenderer.java` for anti-aliased rounded status badges across header, KPI card 1, and the telemetry table.
    - Created `src/motorsense/ui/TemperatureChartPanel.java` rendering a custom `Java2D` `20–140 °C` trend chart with `110.0 °C` dashed crimson threshold, translucent blue area fill, and semantic data markers.
    - Redesigned `src/motorsense/Dashboard.java` (`1320x840`, `ScheduledExecutorService` 1s off-EDT RMI polling, auto-reconnect without blocking dialogs, 4 KPI cards, 64/36 split analytics workspace with live DS Inspector, 25-row telemetry table, `Demo Simulator` toggle, `Inject Anomaly Spike`, `Acknowledge Top Alert (Pop)`, and `Export CSV`).
    - Updated `run.sh` and `run.bat` to include `src/motorsense/ui/*.java`.
    - Verified clean-room build (`rm -rf out`), `RmiServer --memory` + `Gateway` + `FakeSender` + `Dashboard --check` smoke test passed (`Total=3, Abnormal=0, MovingAvg=53.61C, Queue=3/60, ActiveDevices=1`).
- **2026-12-02 20:55:00 IST:**
  - **Step 3 of 3 — Balanced Typography Polish, High-Contrast Linux UI & Full QA Verification:**
    - Upgraded typography in `src/motorsense/ui/Theme.java`, `TemperatureChartPanel.java`, `StatusPill.java`, `StatusPillCellRenderer.java`, and `Dashboard.java` (+2pt to +3pt across headers, `30pt` KPI values, `15pt` health badge, `14pt` DS readouts, `12.5pt` actions/table, `34px` rows).
    - Replaced default Swing buttons/toggles with custom `HighContrastButton` / `HighContrastToggleButton` (`paintComponent` fills + `BasicButtonUI`) and added a 2-row responsive header preventing overlap at `1100–1150px` widths.
    - Added `FlatHeaderRenderer` (`36px`, `#F8FAFC` background, `#334155` `12.5pt` bold text, `1px` bottom `#CBD5E1` border) and moved CSV export off the EDT via `Dashboard.writeReadingsCsv(...)`.
    - Executed end-to-end QA suite against `RmiServer --memory` + `Gateway`: verified clean build (0 errors/warnings), HTTP `201`/`400` validation (`missing temp`, `500C`, `conf 1.5`), all 4 custom Data Structures (`Queue avg=95.50`, `MaxHeap peekMax=121.0C`, `Stack LIFO 114.0 -> 121.0`, `HashTable 2 devices`), CSV export (header + 4 rows), RMI outage `502` -> auto-reconnect `201`, and `./run.sh Dashboard --check` exit code `0`.
- **2026-12-02 21:00:00 IST:**
  - **Step 3 of 3 — GitHub Release Hygiene, Dual ESP32 Split & Evaluator README:**
    - Pruned `lib/mysql-connector-j-9.1.0.tar.gz` and unpacked `lib/mysql-connector-j-9.1.0/` source directory while keeping `lib/mysql-connector-j-9.1.0.jar` (`2.5 MB`), reducing total workspace size from `26 MB+` down to `3.0 MB` (`2.8 MB` excluding `out/`).
    - Created `.gitignore` (excluding `out/`, `*.class`, `*.tar.gz`, `*.zip`, `motorsense_export_*.csv`, `dataset/`, `config.properties`, and OS/IDE clutter) and `config.properties.example` (safe template with `YOUR_MYSQL_PASSWORD`), keeping local `config.properties` intact.
    - Reorganized `esp32/` into `esp32/motorsense_normal/motorsense_normal.ino` (Primary — Ready Now) and `esp32/motorsense_edge_ai_backup/motorsense_edge_ai_backup.ino` (Backup TinyML with `#define EDGE_AI_MODEL_READY 0` guard); removed superseded `esp32/motorsense_esp32/`.
    - Rewrote `README.md` with evaluator-grade architecture diagram, custom Data Structures Big-O table, Light-Mode UI one-click evaluator guide, 38-pin ESP32-WROOM-32D wiring map, quick-start run order, `curl` smoke tests, and honest engineering limitations.
    - Verified clean-room build (`rm -rf out`), `Gateway` + `RmiServer --memory` ingestion, and `./run.sh Dashboard --check` exit code `0`.
- **2026-12-03 23:48:00 IST:**
  - **GitHub Public Release Preparation & Push:**
    - Extracted local WiFi credentials and hotspot IP from `esp32/motorsense_normal/motorsense_normal.ino` into git-ignored `esp32/motorsense_normal/secrets.h`, and added `esp32/motorsense_normal/secrets.h.example` + `.gitignore` exclusion rules so no personal credentials are published.
    - Initialized local Git repository (`main`), merged initial GitHub `README.md` commit preserving full local project files, and pushed to `https://github.com/yokeshwaranarunachalam/MotarScence-AI.git`.
- **2026-12-03 23:55:00 IST:**
  - **Executive Light-Mode Graphics2D Dashboard Overhaul (`src/motorsense/Dashboard.java`):**
    - Refactored `Dashboard.java` into a 100% self-contained pure-Java Swing + `Graphics2D` telemetry cockpit (`1360x860`, `minimumSize 1240x780`, `#F1F5F9` canvas, `#FFFFFF` rounded cards with `#CBD5E1` borders, zero external JARs).
    - Implemented 50 FPS (`20 ms`) `javax.swing.Timer` animations for `RadialThermalGauge` (`240°` arc `20–140 °C`, green/amber/red zones, `110.0 °C` threshold tick, animated needle) and `AcousticMeterAndRingPanel` (10-bar RMS equalizer with dashed `0.45` threshold + animated circular confidence ring).
    - Upgraded trend chart to `InteractiveTrendChartPanel` with `Path2D`, vertical `GradientPaint` fill, status dots, and interactive mouse-hover crosshair tooltip.
    - Upgraded all 4 Data Structure cards (`SegmentedRingBufferBar`, `SeverityProgressBar` + peak badge, `Alert Stack` fixed `GridBagLayout` eliminating vertical clipping, and `DeviceHashTable` `LIVE SENSOR` / `DEMO / SIM` source pill).
    - Added global keyboard shortcuts (`SPACE` Sim, `A` Spike, `P` Pop Alert, `E` Export CSV) and footer toast notifications; verified standalone & full `javac` compile plus `--check` smoke test against `RmiServer --memory` and `Gateway`.
- **2026-12-04 14:39:00 IST:**
  - **Restored Primary ESP32 Sketch & Arduino Sketchbook Mirror:**
    - Inspected `/home/yokesh/motorsense/esp32/motorsense_normal/motorsense_normal.ino`, `~/Arduino`, and `/tmp/arduino-language-server*`: found both workspace `.ino` and `secrets.h` had been overwritten during local buzzer hardware tests, and `~/Arduino/motorsense_normal/` did not yet exist.
    - Recreated concise ESP32-WROOM-32D firmware (`motorsense_normal.ino`, minimum floor `rmsBase = 0.005f`, 15s baseline calibration, `GPIO 4/33/25/26/16/17/27`, `CSV:` stream, 1 Hz `POST /api/readings`) and restored `secrets.h` in both `~/motorsense/esp32/motorsense_normal/` and `~/Arduino/motorsense_normal/`.
- **2026-12-08 09:06:00 IST:**
  - **GitHub Pages Showcase & Repository Sync (`index.html`, `README.md`, `MotorSense-AI`):**
    - Synced documentation and `index.html` showcase with the user's updated hardware pinout (`DS18B20 -> GPIO 19` + `4.7 kΩ`, `BC547` NPN buzzer driver on `GPIO 27` -> `5V`, `34.0 °C` & `4.0x RMS` thresholds) while isolating WiFi credentials into git-ignored `esp32/motorsense_normal/secrets.h`.
    - Built self-contained dark industrial-tech `~/motorsense/index.html` (zero external CDNs) with academic header (`YOKESHWARAN A`, `2117250020528`, RIT Chennai), interactive 5-stage architecture explorer, live telemetry waveform simulator (`Normal Idle`, `Acoustic Knock`, `Overheating`), inline SVG circuit schematic, 38-pin table, and RIT-CSE PO1–PO11 & PSO1–PSO3 mapping table.
    - Updated `README.md` and `.gitignore` (added `bin/`), committed changes, pushed to `https://github.com/yokeshwaranarunachalam/MotorSense-AI.git` (`main`), and enabled GitHub Pages deployment.
- **2026-12-08 09:24:00 IST:**
  - **Actual Light-Mode Cockpit Web Deployment & 24/7 Docker Server + Client Setup:**
    - Replaced `index.html` with a 1:1 Light-Mode web replica of the `Dashboard.java` Cockpit (`#F1F5F9` canvas, white rounded cards, 240° animated thermal gauge, 10-bar acoustic equalizer + confidence ring, interactive crosshair trend chart, all 4 Data Structure cards with working `Acknowledge Top Alert (Pop)`, 25-row telemetry table, `Demo Simulator`, `Inject Anomaly Spike`, `Export CSV`, and keyboard shortcuts).
    - Added CORS support plus `GET /`, `GET /api/dashboard`, and `POST /api/alerts/ack` endpoints to `Gateway.java`, enabling `https://yokeshwaranarunachalam.github.io/MotorSense-AI/` (and `http://localhost:8080/`) to stream live data directly from the Java RMI + MySQL backend with automatic in-browser Data Structures fallback when offline.
    - Added `MOTORSENSE_GATEWAY_URL` and `MOTORSENSE_INTERVAL_MS` environment overrides in `FakeSender.java`.
    - Added `Dockerfile`, `.dockerignore`, and `docker-start.sh` running `motorsense-server` (`RmiServer` + `Gateway`) continuously (`--restart unless-stopped`) connected to live MySQL (with optional `--sim` flag for `FakeSender` when no ESP32 hardware is attached).
- **2026-12-08 09:50:00 IST:**
  - **Cleaned Synthetic Simulator Interference for Live ESP32 Submission:**
    - Stopped/removed `motorsense-client` (`FakeSender`) which was interleaving random `esp32-sim-01` values (`68–122 °C`) alongside live physical `esp32-motor-01` telemetry (`~27.8–32.5 °C`).
    - Purged synthetic test rows (`device_id <> 'esp32-motor-01'`) from `motorsense.readings` and restarted `motorsense-server` so all 4 Data Structures reflect real hardware readings only.
    - Updated `docker-start.sh` so `FakeSender` only launches when `--sim` is explicitly passed.
