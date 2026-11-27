#!/bin/bash
# Runs one scenario on Dex through MSC Logger 2. Usage: ./run_scenario.sh <name> "<Client env>" "<browser options>"
set -u
cd "$(dirname "$0")"
NAME=$1; RPENV=${2:-}; VOPTS=${3:-}
JAVA="${JAVA_HOME:-$(/usr/libexec/java_home)}/bin/java"
JAR=../../frontend/msc-logger-2/msc-logger-2.jar
RUN=runs/$NAME; mkdir -p "$RUN"; rm -f "$RUN/events.jsonl"
sed -e "s#\"sessionId\": \"dex\"#\"sessionId\": \"dex-$NAME\"#" -e "s#\"eventLog\": \"events.jsonl\"#\"eventLog\": \"$RUN/events.jsonl\"#" config-dex.json > "$RUN/config.json"
pkill -f 'eu.fbk.msclogger.StandaloneProxy' ; pkill -f 'rp/rp.py' ; sleep 1
nohup "$JAVA" -cp "$JAR" eu.fbk.msclogger.StandaloneProxy "$RUN/config.json" > "$RUN/proxy.log" 2>&1 &
env $RPENV HTTP_PROXY=http://127.0.0.1:8082 nohup python3 -I rp/rp.py > "$RUN/rp.log" 2>&1 &
sleep 2
echo "== scenario $NAME (RP: ${RPENV:-defaults}; browser: ${VOPTS:-plain})"
python3 -I verify_flow.py --proxy http://127.0.0.1:8081 $VOPTS
sleep 1
pkill -f 'eu.fbk.msclogger.StandaloneProxy' ; pkill -f 'rp/rp.py'
