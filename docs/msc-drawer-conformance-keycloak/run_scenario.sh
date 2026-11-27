#!/bin/bash
# Runs one scenario: restarts the logger proxy and the test Client with the given settings, replays the login
# through the proxy, and leaves the enriched events in runs/<name>/events.jsonl (also shown in MSC Drawer,
# session "kc-<name>", at http://localhost:5001).
# Usage: ./run_scenario.sh <name> "<RP environment>" "<verify_flow.py options>"
set -u
cd "$(dirname "$0")"
NAME=$1; RPENV=${2:-}; VOPTS=${3:-}
JAVA="${JAVA_HOME:-$(/usr/libexec/java_home)}/bin/java"
JAR=../../frontend/msc-logger-2/msc-logger-2.jar
RUN=runs/$NAME; mkdir -p "$RUN"; rm -f "$RUN/events.jsonl"
# AS_HOST and REALM_PATH select the OpenID Provider (default: Keycloak 26 on 8080, realm msc-study)
AS_HOST=${AS_HOST:-localhost:8080}; REALM_PATH=${REALM_PATH:-/realms/msc-study}
sed -e 's#"webapp": "http://localhost:5000"#"webapp": "http://localhost:5001"#' \
    -e "s#\"sessionId\": \"keycloak-study\"#\"sessionId\": \"kc-$NAME\"#" \
    -e "s#\"eventLog\": \"events.jsonl\"#\"eventLog\": \"$RUN/events.jsonl\"#" \
    -e "s#localhost:8080#$AS_HOST#g" -e "s#/realms/msc-study#$REALM_PATH#g" \
    config/oidc-keycloak.json > "$RUN/config.json"
RPENV="$RPENV ISSUER=http://$AS_HOST$REALM_PATH"
curl -s -X DELETE "http://localhost:5001/api/message/kc-$NAME" > /dev/null
pkill -f 'eu.fbk.msclogger.StandaloneProxy' ; pkill -f 'rp/rp.py' ; sleep 1
nohup "$JAVA" -cp "$JAR" eu.fbk.msclogger.StandaloneProxy "$RUN/config.json" > "$RUN/proxy.log" 2>&1 &
env $RPENV HTTP_PROXY=http://127.0.0.1:8082 nohup python3 -I rp/rp.py > "$RUN/rp.log" 2>&1 &
sleep 2
echo "== scenario $NAME (RP: ${RPENV:-defaults}; browser: ${VOPTS:-plain})"
python3 -I verify_flow.py --proxy http://127.0.0.1:8081 $VOPTS
sleep 1
python3 -I - "$RUN/events.jsonl" <<'EOF'
import json, sys
for i, l in enumerate(open(sys.argv[1]), 1):
    e = json.loads(l)
    md = {k: v['value'][:24] for k, v in e['metadata'].items() if k in ('state', 'redirect_uri', 'code', 'error')}
    print(f"{i:2}. {e['src']:>10} -> {e['dst']:<10} {e['label']:<13} {e['http'][:58]:<58} {md}" + (f"  ANOMALOUS: {e['anomalies']}" if e['anomalous'] else ''))
EOF
