#!/usr/bin/env bash
# Campagne de performance (partie D) : 3 clients x 5 charges.
# Usage : ./scripts/bench.sh eureka   (la pile correspondante doit tourner)
set -euo pipefail
MODE=${1:-eureka}
DURATION=${DURATION:-15}
WARMUP=${WARMUP:-5}
LOADS=${LOADS:-"10 50 100 200 500"}
cd "$(dirname "$0")/.."
CSV=results/perf-$MODE.csv
rm -f "$CSV"

for threads in $LOADS; do
  for method in rest feign webclient; do
    java load-test/LoadTest.java load \
      --url "http://localhost:8082/api/clients/1/car/$method" \
      --threads "$threads" --duration "$DURATION" --warmup "$WARMUP" \
      --label "$MODE/$method" \
      --metrics http://localhost:8082,http://localhost:8081 \
      --csv "$CSV"
    sleep 3
  done
done
echo "Résultats : $CSV"
