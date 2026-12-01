#!/usr/bin/env bash
set -euo pipefail
RESOURCE=$1
cd "$(dirname "$0")/.."
MON=performance-results/monitoring
mkdir -p "$MON"
mvn -q test-compile
java -jar src/runTodoManagerRestAPI-1.5.5.jar > "$MON/$RESOURCE-server.txt" 2>&1 &
SERVER=$!
until curl -s -o /dev/null localhost:4567/todos; do sleep 0.5; done
vmstat -t -S M 1 > "$MON/$RESOURCE-vmstat.txt" &
VMSTAT=$!
pidstat -h -r -u -p "$SERVER" 1 > "$MON/$RESOURCE-pidstat-server.txt" &
PIDSTAT=$!
mvn -q exec:java -Dexec.mainClass=performance.PerformanceExperiment -Dexec.classpathScope=test \
    -Dexec.args="$RESOURCE" 2>&1 | tee "$MON/$RESOURCE-console.txt"
kill "$VMSTAT" "$PIDSTAT"
curl -s localhost:4567/shutdown > /dev/null || true
wait "$SERVER" || true
