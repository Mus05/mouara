#!/usr/bin/env bash
# Runs Mouara with a DevHooks script and saves screenshots outside OneDrive.
#   ./dev-run.sh "play:some_song,wait:6000,player,shot:player,exit"
cd "$(dirname "$0")"
export JAVA_HOME="C:/Users/User/AppData/Local/MuaraTools/jdk21"
SH="C:/Users/User/AppData/Local/MuaraTools/build-mouara-pc/shots"
mkdir -p "$SH"
timeout "${2:-240}" ./gradlew run --project-cache-dir "C:/Users/User/AppData/Local/MuaraTools/build-mouara-pc/.gradle-project" \
  -PmouaraArgs="-Dmouara.script=$1 -Dmouara.shotDir=$SH -Dmouara.debug=${MOUARA_DEBUG:-false} -Dmouara.mute=true -Dmouara.data=C:/Users/User/AppData/Local/MuaraTools/build-mouara-pc/devdata -Dmouara.cache=C:/Users/User/AppData/Local/MuaraTools/build-mouara-pc/devcache ${MOUARA_EXTRA:-}" 2>&1 \
  | grep -vE '^\s*$|Deprecated|Gradle version|suppress|Solution|Daemon|NO-SOURCE|SKIPPED|UP-TO-DATE|^> Task|Problems report|actionable|Configure project'
