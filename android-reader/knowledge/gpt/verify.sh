#!/usr/bin/env bash
# Run with a full repository checkout and the same three jars used by android-reader/exam/run-exam.sh.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
cd "$here/../../.."
app=android-reader
tools="$(realpath "${TOOLS:?set TOOLS to android-build-tools}")"
out="$(realpath -m "${1:-$(mktemp -d)}")"
mkdir -p "$out/classes"
core="$app/src/tw/poepocket/reader/TradeFinder.java"
itemdb="$app/assets/itemdb"
official="$app/assets/appraiser/data/poe1"
cp_="$tools/json.jar:$tools/android-compile.jar:$tools/jsoup.jar"
readarray -t lock < <(python3 - "$here/manifest.json" <<'PY'
import json, sys
m=json.load(open(sys.argv[1]))
print(m["baseline_commit"])
print(m["inputs"]["baseline"]["git_blob"])
PY
)
python3 "$here/build.py" --baseline "$itemdb/search-knowledge.tsv.gz" --catalog "$itemdb/stat-catalog.tsv.gz" \
  --aliases "$itemdb/aliases.tsv" --items-tw "$official/cmn-Hant/items.ndjson" --items-en "$official/en/items.ndjson" \
  --stats-tw "$official/cmn-Hant/stats.ndjson" --stats-en "$official/en/stats.ndjson" --core "$core" \
  --commit "${lock[0]}" --baseline-git-blob "${lock[1]}" --out "$out"
for file in manifest.json stat-delta.tsv term-delta.tsv conflicts.tsv; do cmp "$here/$file" "$out/$file"; done
javac -nowarn -encoding UTF-8 -cp "$cp_" -sourcepath "$app/src" -d "$out/classes" \
  "$app/tests/ExamRunner.java" "$here/BrainText.java" "$here/BrainCheck.java"
java -Xmx1400m -cp "$cp_:$out/classes" tw.poepocket.reader.BrainCheck \
  "$official/cmn-Hant/items.ndjson" "$itemdb/aliases.tsv" "$itemdb/stat-catalog.tsv.gz" \
  "$itemdb/search-knowledge.tsv.gz" "$out/search-knowledge.gpt.tsv.gz" "$out" \
  "$app/exam/rounds/round-001/questions.jsonl" "$app/assets/build-shopping/righteous-fire-chieftain-330.json" \
  "$out/evidence" "${lock[0]}"
python3 "$here/evidence/export_exam.py" "$out/evidence" "$out/evidence/round-001-final-json.jsonl"
