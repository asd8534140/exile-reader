#!/usr/bin/env bash
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
cd "$here/../../.."
app=android-reader
assets="$app/assets"
db="$assets/itemdb"
tools="$(realpath "${TOOLS:?set TOOLS to android-build-tools}")"
classes="$(mktemp -d)"
trap 'rm -rf "$classes"' EXIT
cp_="$tools/json.jar:$tools/android-compile.jar:$tools/jsoup.jar:$tools/ort.jar:$tools/luaj.jar"
javac -encoding UTF-8 -cp "$cp_" -sourcepath "$app/src" -d "$classes" \
  "$app/tests/BrainPetIntegrationCheck.java" "$app/tests/ClaudePetPackCheck.java"
java -Xmx1024m -cp "$classes:$cp_" tw.poepocket.reader.BrainPetIntegrationCheck \
  "$assets" "$db/search-knowledge.tsv.gz" "$db/stat-catalog.tsv.gz" "$assets/appraiser/data/poe1" \
  "$assets/pet/orange-maid" "$db/aliases.tsv" "$here/light-of-meaning-repro.json"
java -cp "$classes:$cp_" tw.poepocket.reader.ClaudePetPackCheck "$assets/pet"
