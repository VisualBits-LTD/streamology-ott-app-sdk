#!/usr/bin/env bash
# Exits 0 when the active JDK is usable by Gradle 8.14 + Kotlin 2.0 (17 to 24); prints a status line otherwise.
set -u
JAVA_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}java"
v="$("$JAVA_BIN" -version 2>&1 | sed -n '1s/.*version "\([0-9]*\).*/\1/p')"
if [ -z "$v" ]; then
  echo '{"component":"androidtv-firetv","check":"jdk","status":"blocked","detail":"no java found; install JDK 17 and set JAVA_HOME"}'; exit 1
fi
if [ "$v" -lt 17 ] || [ "$v" -gt 24 ]; then
  echo "{\"component\":\"androidtv-firetv\",\"check\":\"jdk\",\"status\":\"blocked\",\"detail\":\"JDK $v unsupported; use JDK 17 (set JAVA_HOME)\"}"; exit 1
fi
echo "{\"component\":\"androidtv-firetv\",\"check\":\"jdk\",\"status\":\"pass\",\"detail\":\"JDK $v\"}"
