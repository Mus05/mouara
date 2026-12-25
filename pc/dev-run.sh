#!/usr/bin/env bash
# Runs Mouara with a DevHooks script and saves screenshots outside OneDrive.
#   ./dev-run.sh "play:some_song,wait:6000,player,shot:player,exit"
cd "$(dirname "$0")"
: "${JAVA_HOME:?Set JAVA_HOME to a JDK 21}"
OUT="${MOUARA_OUT:-$PWD/build/dev}"
SH="$OUT/shots"
mkdir -p "$SH"
timeout "${2:-240}" ./gradlew --no-daemon run --project-cache-dir "$OUT/.gradle-project" \
  -PmouaraArgs="-Dmouara.script=$1 -Dmouara.shotDir=$SH -Dmouara.debug=${MOUARA_DEBUG:-false} -Dmouara.mute=true -Dmouara.data=$OUT/devdata -Dmouara.cache=$OUT/devcache ${MOUARA_EXTRA:-}" 2>&1 \
  | grep -vE '^\s*$|Deprecated|Gradle version|suppress|Solution|Daemon|NO-SOURCE|SKIPPED|UP-TO-DATE|^> Task|Problems report|actionable|Configure project'
