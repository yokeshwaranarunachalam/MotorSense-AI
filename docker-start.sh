#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"

MODE="${1:-mysql}" # pass "--memory" to run without MySQL

echo "=== Building motorsense:latest Docker image ==="
docker build -t motorsense:latest .

echo "=== Cleaning previous containers ==="
docker rm -f motorsense-client motorsense-server 2>/dev/null || true

RMI_ARGS=""
if [ "$MODE" = "--memory" ]; then
    RMI_ARGS="--memory"
fi

echo "=== Starting motorsense-server (RmiServer + Gateway on ports 1099 & 8080) ==="
docker run -d \
  --name motorsense-server \
  --network host \
  --restart unless-stopped \
  -v "$(pwd)/config.properties:/app/config.properties:ro" \
  motorsense:latest \
  sh -c "java -cp out:lib/* motorsense.RmiServer ${RMI_ARGS} & sleep 3 && exec java -cp out:lib/* motorsense.Gateway"

sleep 4

echo "=== Starting motorsense-client (FakeSender telemetry stream @ 2s interval) ==="
docker run -d \
  --name motorsense-client \
  --network host \
  --restart unless-stopped \
  -e MOTORSENSE_GATEWAY_URL="http://localhost:8080/api/readings" \
  -e MOTORSENSE_INTERVAL_MS="2000" \
  -v "$(pwd)/config.properties:/app/config.properties:ro" \
  motorsense:latest \
  java -cp out:lib/* motorsense.FakeSender

echo "=== Container Status ==="
docker ps --filter "name=motorsense-" --format "table {{.Names}}\t{{.Status}}\t{{.RunningFor}}"
