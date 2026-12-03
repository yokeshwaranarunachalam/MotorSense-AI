#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"

if [ $# -lt 1 ]; then
    echo "================================================================="
    echo "MOTORSENSE AI - Application Launcher"
    echo "================================================================="
    echo "Usage: ./run.sh <ClassName> [args...]"
    echo ""
    echo "Available Classes (simple or full package name):"
    echo "  RmiServer     (or motorsense.RmiServer)    [--memory]"
    echo "  Gateway       (or motorsense.Gateway)"
    echo "  Dashboard     (or motorsense.Dashboard)    [--check]"
    echo "  FakeSender    (or motorsense.FakeSender)"
    echo ""
    echo "Examples:"
    echo "  ./run.sh RmiServer --memory"
    echo "  ./run.sh RmiServer"
    echo "  ./run.sh Gateway"
    echo "  ./run.sh Dashboard"
    echo "  ./run.sh Dashboard --check"
    echo "  ./run.sh FakeSender"
    echo "================================================================="
    exit 1
fi

mkdir -p out
javac -encoding UTF-8 -cp "lib/*" -d out src/motorsense/*.java src/motorsense/ds/*.java src/motorsense/ui/*.java

RAW_CLASS="$1"
shift

# Normalize class name so both "RmiServer" and "motorsense.RmiServer" work
if [[ "$RAW_CLASS" != motorsense.* ]]; then
    MAIN_CLASS="motorsense.$RAW_CLASS"
else
    MAIN_CLASS="$RAW_CLASS"
fi

exec java -cp "out:lib/*" "$MAIN_CLASS" "$@"
