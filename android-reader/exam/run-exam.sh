#!/usr/bin/env bash
# 批次考試：用 App 真正的本機解析核心作答（BuildShopping → TradeFinder），不呼叫任何網路／付費 AI。
#   exam/run-exam.sh <輪次，例如 001> [題目檔]      題目預設 exam/rounds/round-<輪次>/questions.jsonl
# 需要：TOOLS=android-build-tools（json.jar android-compile.jar jsoup.jar）。在 repo 根目錄或 android-reader 內執行皆可。
set -euo pipefail
cd "$(dirname "$0")/.."
ROUND="${1:?輪次，例如 001}"
DIR="${OUT_DIR:-exam/rounds/round-$ROUND}"
Q="${2:-$DIR/questions.jsonl}"
TOOLS="${TOOLS:?TOOLS 目錄（含 json.jar android-compile.jar jsoup.jar）}"
CP="$TOOLS/json.jar:$TOOLS/android-compile.jar:$TOOLS/jsoup.jar"
VERSION="$(grep -o 'versionName="[^"]*"' AndroidManifest.xml | head -1 | cut -d'"' -f2)"
COMMIT="$(git rev-parse --short HEAD 2>/dev/null || echo unknown)"
OUT="$(mktemp -d)"
javac -nowarn -encoding UTF-8 -cp "$CP" -sourcepath src -d "$OUT" tests/ExamRunner.java 2>&1 | grep -v '^Note\|^Picked' || true
mkdir -p "$DIR"
java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp "$CP:$OUT" tw.poepocket.reader.ExamRunner \
  assets/appraiser/data/poe1/cmn-Hant/items.ndjson assets/itemdb/aliases.tsv assets/itemdb/search-knowledge.tsv.gz \
  assets/build-shopping/righteous-fire-chieftain-330.json "$Q" "$VERSION" "$COMMIT" "$DIR/answers.jsonl" 2>&1 | grep -v '^Picked'
echo "version $VERSION commit $COMMIT → $DIR/answers.jsonl"
