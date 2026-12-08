#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"

RMI_ARGS=""
START_SIM="false"

for arg in "$@"; do
    case "$arg" in
        --memory) RMI_ARGS="--memory" ;;
        --sim)    START_SIM="true" ;;
    esac
done

echo "=== Building motorsense:latest Docker image ==="
docker build -t motorsense:latest .

echo "=== Cleaning previous containers ==="
docker rm -f motorsense-client motorsense-server 2>/dev/null || true

echo "=== Starting motorsense-server (RmiServer + Gateway + Web Cockpit on ports 1099 & 8080) ==="
docker run -d \
  --name motorsense-server \
  --network host \
  --restart unless-stopped \
  -v "$(pwd)/config.properties:/app/config.properties:ro" \
  motorsense:latest \
  sh -c "java -cp out:lib/* motorsense.RmiServer ${RMI_ARGS} & sleep 3 && exec java -cp out:lib/* motorsense.Gateway"

if [ "$START_SIM" = "true" ]; then
    sleep 4
    echo "=== Starting motorsense-client (FakeSender @ 2s interval) ==="
    docker run -d \
      --name motorsense-client \
      --network host \
      --restart unless-stopped \
      -e MOTORSENSE_GATEWAY_URL="http://localhost:8080/api/readings" \
      -e MOTORSENSE_INTERVAL_MS="2000" \
      -v "$(pwd)/config.properties:/app/config.properties:ro" \
      motorsense:latest \
      java -cp out:lib/* motorsense.FakeSender
else
    echo "=== FakeSender skipped (live ESP32 mode). Pass --sim to enable FakeSender. ==="
fi

echo "=== Container Status ==="
docker ps --filter "name=motorsense-" --format "table {{.Names}}\t{{.Status}}\t{{.RunningFor}}"
