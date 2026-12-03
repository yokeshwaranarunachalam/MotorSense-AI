#!/usr/bin/env python3
"""
MOTORSENSE AI - Serial Dataset Collection Utility
Captures real-time sensor telemetry from ESP32 over USB Serial and saves
Edge Impulse-ready CSV datasets for motor abnormality classification.

Usage:
    python3 tools/collect_data.py --port /dev/ttyUSB0 --baud 115200 --label normal --duration 60
    python3 tools/collect_data.py --port COM3 --label abnormal --duration 120
"""

import argparse
import os
import sys
import time
from datetime import datetime

# Try importing pyserial with graceful guidance if missing
try:
    import serial
    import serial.tools.list_ports
except ImportError:
    print("\n[ERROR] 'pyserial' package is not installed.")
    print("Please install it using: pip install pyserial (or python3 -m pip install pyserial)\n")
    sys.exit(1)


def parse_telemetry_line(raw_line):
    """
    Parses a telemetry line from ESP32.
    Accepts prefixed lines: "CSV,tempC,soundRms,status,confidence"
    or raw comma-delimited numeric lines.
    Returns dict with values or None if not parseable.
    """
    line = raw_line.strip()
    if not line:
        return None

    # Handle explicit CSV prefix from firmware
    if line.startswith("CSV:"):
        parts = line[4:].strip().split(",")
    elif line.startswith("CSV,"):
        parts = line[4:].strip().split(",")
    else:
        # Check if line looks like comma-delimited sensor data
        parts = line.split(",")

    # Expected: [tempC, soundRms, status, confidence] or [tempC, soundRms]
    try:
        temp_c = float(parts[0].strip())
        sound_rms = float(parts[1].strip())
        status = parts[2].strip() if len(parts) > 2 else "UNKNOWN"
        conf = float(parts[3].strip()) if len(parts) > 3 else 1.0
        return {
            "tempC": temp_c,
            "soundRms": sound_rms,
            "status": status,
            "conf": conf
        }
    except (ValueError, IndexError):
        return None


def main():
    parser = argparse.ArgumentParser(description="MOTORSENSE AI Serial Telemetry Dataset Logger")
    parser.add_argument("--port", type=str, default=None,
                        help="Serial port (e.g., /dev/ttyUSB0, /dev/ttyACM0, COM3). Defaults to first detected port.")
    parser.add_argument("--baud", type=int, default=115200, help="Baud rate (default: 115200)")
    parser.add_argument("--label", type=str, required=True, choices=["normal", "abnormal"],
                        help="Data label: 'normal' or 'abnormal'")
    parser.add_argument("--duration", type=int, default=60, help="Collection duration in seconds (default: 60)")
    parser.add_argument("--outdir", type=str, default="dataset", help="Output directory (default: dataset)")

    args = parser.parse_args()

    # Auto-detect serial port if not provided
    port = args.port
    if not port:
        ports = list(serial.tools.list_ports.comports())
        if not ports:
            print("\n[ERROR] No serial ports found! Please connect ESP32 via USB and check dmesg or Device Manager.")
            sys.exit(1)
        port = ports[0].device
        print(f"[Info] Auto-detected Serial Port: {port} ({ports[0].description})")

    # Ensure dataset directory exists
    os.makedirs(args.outdir, exist_ok=True)
    timestamp_str = datetime.now().strftime("%Y%m%d_%H%M%S")
    filename = f"{args.label}_{timestamp_str}.csv"
    filepath = os.path.join(args.outdir, filename)

    print("=================================================================")
    print("MOTORSENSE AI - Real-Time Dataset Collector")
    print("=================================================================")
    print(f"Target Port : {port} @ {args.baud} baud")
    print(f"Class Label : {args.label.upper()}")
    print(f"Duration    : {args.duration} seconds")
    print(f"Output File : {filepath}")
    print("=================================================================\n")

    try:
        ser = serial.Serial(port, args.baud, timeout=1.0)
        time.sleep(2.0)  # Allow ESP32 boot reset to settle
    except serial.SerialException as e:
        print(f"\n[ERROR] Could not open serial port {port}: {e}")
        print("Tip: On Linux, ensure user is in 'dialout' group: sudo usermod -aG dialout $USER\n")
        sys.exit(1)

    print("[Ready] Listening for telemetry... (Press Ctrl+C to cancel early)\n")

    samples_collected = 0
    start_time = time.time()
    clipping_warnings = 0

    with open(filepath, "w", encoding="utf-8") as f:
        # Edge Impulse standard time-series header
        f.write("timestamp_ms,temperature_c,sound_rms,label\n")

        try:
            while (time.time() - start_time) < args.duration:
                line = ser.readline().decode("utf-8", errors="replace").strip()
                if not line:
                    continue

                parsed = parse_telemetry_line(line)
                if parsed:
                    elapsed_ms = int((time.time() - start_time) * 1000)
                    temp = parsed["tempC"]
                    rms = parsed["soundRms"]

                    # Sensor range & clipping safety checks
                    warning = ""
                    if temp > 105.0:
                        warning = " [HOT! >105C]"
                    elif temp < -10.0 or temp > 150.0:
                        warning = " [SENSOR DISCONNECTED / RANGE FAULT]"

                    if rms > 0.90:
                        clipping_warnings += 1
                        warning += " [AUDIO CLIPPING >0.90]"

                    f.write(f"{elapsed_ms},{temp:.2f},{rms:.4f},{args.label}\n")
                    f.flush()
                    samples_collected += 1

                    elapsed_s = int(time.time() - start_time)
                    remaining_s = max(0, args.duration - elapsed_s)
                    print(f"[{elapsed_s:03d}s / rem:{remaining_s:03d}s] Sample #{samples_collected:03d} -> "
                          f"Temp: {temp:5.2f}°C | Sound RMS: {rms:6.4f} | Label: {args.label.upper()}{warning}")
                else:
                    # Echo boot, calibration, or debug logs
                    if "Calibration" in line or "WiFi" in line or "Warning" in line:
                        print(f"  [ESP32] {line}")

        except KeyboardInterrupt:
            print("\n[Info] Collection stopped by user.")
        finally:
            ser.close()

    print("\n=================================================================")
    print("Collection Summary")
    print("=================================================================")
    print(f"Total Samples Saved : {samples_collected}")
    print(f"Audio Clipping Count: {clipping_warnings}")
    print(f"Saved Dataset File  : {filepath}")
    if samples_collected > 0:
        print("[SUCCESS] Dataset file is formatted and ready for Edge Impulse Studio!")
    else:
        print("[WARNING] Zero valid telemetry samples collected. Check ESP32 baud rate or wiring.")
    print("=================================================================\n")


if __name__ == "__main__":
    main()
