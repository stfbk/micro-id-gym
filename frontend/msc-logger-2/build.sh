#!/bin/bash
# Builds msc-logger-2.jar (Burp extension + standalone proxy) and runs the tests.
# The legacy Burp Extender API interfaces are taken, at compile time only, from the original msc-logger.jar.
set -euo pipefail
cd "$(dirname "$0")"
JAVA_HOME="${JAVA_HOME:-$(/usr/libexec/java_home 2>/dev/null)}"
OLD_JAR="${OLD_JAR:-../pentesting-tools/msc-logger.jar}"
rm -rf build && mkdir -p build/api build/classes build/test
(cd build/api && unzip -q "../../$OLD_JAR" 'burp/I*.class')
"$JAVA_HOME/bin/javac" --release 11 -d build/classes -cp build/api $(find src -name '*.java')
"$JAVA_HOME/bin/jar" --create --file msc-logger-2.jar -C build/classes .
"$JAVA_HOME/bin/javac" --release 11 -d build/test -cp build/classes $(find test -name '*.java')
"$JAVA_HOME/bin/java" -cp build/classes:build/test eu.fbk.msclogger.PipelineTest config/oidc-example.json
"$JAVA_HOME/bin/java" -cp build/classes:build/test eu.fbk.msclogger.conformance.CheckerTest config/reference-oidc-code-confidential.json
