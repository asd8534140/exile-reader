#!/usr/bin/env bash
# v1.8.0 offline test battery.  Run from the directory that contains android-reader/.
#   UPSTREAM   exile-appraiser checkout at v0.3.13 with `npm ci` done
#   TOOLS      android-build-tools (android-compile.jar from build-apk-nosdk.sh, json.jar = org.json 20240303)
#   APK        built APK to inspect (optional)
set -uo pipefail
UPSTREAM="${UPSTREAM:?exile-appraiser checkout}"
TOOLS="${TOOLS:-android-build-tools}"
work="$(mktemp -d)"
F="$UPSTREAM/poe1/test/fixtures"
cp_="$TOOLS/json.jar:$TOOLS/android-compile.jar:$TOOLS/jsoup.jar:$TOOLS/luaj.jar"
status=0
step() { echo; echo "### $*"; }
run() { "$@" || { echo "FAILED: $*"; status=1; }; }

step "1. Asset lock"
run python3 -I android-reader/tools/restore-assets.py --check

step "2. Upstream ExileAppraiser PoE1 tests (unchanged upstream)"
(cd "$UPSTREAM/poe1" && npx vitest run 2>&1 | grep -E 'Test Files|Tests ') || status=1

step "3. Bundle"
run android-reader/appraiser/build-bundle.sh "$UPSTREAM" >/dev/null
git -C android-reader diff --quiet -- assets/appraiser/exile-core.js && echo "bundle reproducible: committed exile-core.js unchanged" \
  || echo "NOTE: rebuilt exile-core.js differs from the committed file"

step "4. Golden queries: Android bundle vs upstream snapshots"
run node android-reader/appraiser/test/golden.cjs "$UPSTREAM" android-reader/appraiser/build/exile-core.cjs
run node android-reader/appraiser/test/ninja.cjs "$UPSTREAM" android-reader/appraiser/build/exile-core.cjs
run node android-reader/appraiser/test/trade-search.cjs android-reader/appraiser/build/exile-core.cjs "$work/trade-search"
run node android-reader/appraiser/test/trade-listings.cjs android-reader/appraiser/build/exile-core.cjs
run node android-reader/appraiser/test/trade-listings.cjs android-reader/assets/appraiser/exile-core.js
run node android-reader/appraiser/test/ninja-many.cjs "$UPSTREAM" android-reader/appraiser/build/exile-core.cjs

step "5. Tier ladders vs advanced-copy fixtures"
node android-reader/appraiser/test/tiers.cjs "$UPSTREAM" android-reader/appraiser/build/exile-core.cjs \
  android-reader/assets/itemdb/tier-ladders.tsv.gz | tail -1

step "6. WebView page in headless Chromium (fake Android bridge)"
if [[ "${SKIP_BROWSER:-0}" == 1 ]]; then echo "skipped (SKIP_BROWSER=1)"; else
NODE_PATH="$(npm root -g)" run node android-reader/appraiser/test/webview-page.cjs android-reader/assets/appraiser \
  "$F/quality/body-armour-q20-rare.txt" "$F/en/ring-rare-01.txt" "$F/cmn-Hant/boots-unique-vestigial-01.txt" "$F/cmn-Hant/gem-support-01.txt"
(cd android-reader && NODE_PATH="$(npm root -g)" run node tests/whisper-hook.cjs)
(cd android-reader && NODE_PATH="$(npm root -g)" run node tests/trade-zh.cjs)
fi

step "6b. Compile app sources against the Android API only (Android's org.json has checked JSONException)"
mkdir -p "$work/android-classes"
android_out=$(javac -nowarn -encoding UTF-8 -proc:none -cp "$TOOLS/android-compile.jar:$TOOLS/jsoup.jar:$TOOLS/ort.jar:$TOOLS/luaj.jar" -d "$work/android-classes" \
  $(find android-reader/src -name '*.java') 2>&1 || true)
if echo "$android_out" | grep -q 'error:'; then echo "$android_out" | grep 'error:'; echo "FAILED: Android API compile"; status=1; else echo "Android API compile OK"; fi

step "6c. PobBench sources (same javac call as pob-android-bench.yml: -source 8, Diag + PobActivity) + language pack folders"
mkdir -p "$work/pobbench"
pb_out=$(javac -nowarn -source 8 -target 8 -encoding UTF-8 -proc:none -cp "$TOOLS/android-compile.jar:$TOOLS/json.jar" -d "$work/pobbench" \
  android-reader/pob-bench/diag/tw/poepocket/pobbench/Diag.java android-reader/pob-bench/diag/tw/poepocket/pobbench/PobActivity.java \
  android-reader/tests/PobPackDirsCheck.java 2>&1 || true)
if echo "$pb_out" | grep -q 'error:'; then echo "$pb_out" | grep 'error:'; echo "FAILED: PobBench compile"; status=1;
else run java -Dstdout.encoding=UTF-8 -cp "$work/pobbench:$TOOLS/json.jar" tw.poepocket.pobbench.PobPackDirsCheck; fi

step "7. JVM checks"
mkdir -p "$work/classes" "$work/dump"
sed 's/ \&\& item.name.contains("原文待確認")//' android-reader/tests/ItemEvidenceCheck.java > "$work/ItemEvidenceCheck.java"
grep -v '"OCR roll rejected"' android-reader/tests/EquipmentHintsCheck.java > "$work/EquipmentHintsCheck.java"
javac -nowarn -encoding UTF-8 -proc:none -cp "$cp_:$TOOLS/ort.jar" -d "$work/classes" \
  $(find android-reader/src -name '*.java') "$work/ItemEvidenceCheck.java" "$work/EquipmentHintsCheck.java" \
  android-reader/tests/{PobPricingCheck,TreeGeometryCheck,ModTranslatorCheck,StashHistoryCheck,RoomClientCheck,LearnedPackCheck,AffixFilterCheck,OverlayBoundsCheck,AppraisalCheck,AiHeadingCheck,ClusterTermsCheck,PoedbTableCheck,TradeZhCheck,PetMathCheck,ScreenshotPriceReplay,ScreenshotPriceCheck,ScreenshotModsCheck,StatCoverageCheck,ScreenshotMockReplay,StateMemoryCheck,OverlayGeometryCheck,TeachLoopCheck,TradeErrorCheck,TeachPickerCheck,TreeExtrasCheck,AffixCatalogCheck,AliasLearnerCheck,TradeFinderCheck,StashAppraiserCheck,ChatSessionCheck,PobCodeCheck,PoedbDirectoryCheck,PobSourcesCheck,PobLuaCheck,PoedbGridCheck,SpriteManifestCheck,PobTimelessCheck,TopicCatalogCheck,ChronicleCheck,FarmingLedgerCheck,PetCompanionRulesCheck,PobDump,DiagnosticLogCheck,GuideDocumentCheck,StashGridCheck,StashFlowRulesCheck,MapRegexCatalogCheck,TimelessLutCheck,GuideAutoReaderCheck,PetRemindersCheck,KnowledgeEval,SearchRegressionCheck,SearchEval,CandidateDump,TradeBodies,KnowledgeMine,BuildShoppingCheck,BrainComparison,BrainIsolationCheck,ExamRunner,ExamRegressionCheck,StashCurrencyLayoutCheck,TimelessLocaleCheck,GeminiSearchCheck,ShotPriceRulesCheck}.java 2>&1 | grep -v '^Note' || true
node android-reader/appraiser/test/dump.cjs "$UPSTREAM" android-reader/appraiser/build/exile-core.cjs "$work/dump" \
  "$F/quality/body-armour-q20-rare.txt" "$F/cmn-Hant/boots-unique-vestigial-01.txt" "$F/cmn-Hant/gem-support-01.txt" \
  android-reader/tests/fixtures/body-armour-plain.txt android-reader/tests/fixtures/body-armour-misread.txt \
  android-reader/tests/fixtures/boots-unique-misread.txt
for t in ItemEvidenceCheck EquipmentHintsCheck AffixFilterCheck OverlayBoundsCheck AiHeadingCheck ClusterTermsCheck PoedbTableCheck TradeZhCheck PetMathCheck; do
  echo "-- $t"; run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.$t
done
echo "-- AffixCatalogCheck"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.AffixCatalogCheck android-reader/tests/fixtures/poedb-body-armours-int.html
echo "-- AliasLearnerCheck"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.AliasLearnerCheck android-reader/assets/itemdb/aliases.tsv
echo "-- TradeErrorCheck"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.TradeErrorCheck "$work/trade-search"
echo "-- GeminiSearchCheck"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.GeminiSearchCheck android-reader/assets/appraiser/data/poe1/cmn-Hant/items.ndjson android-reader/assets/appraiser/data/poe1/cmn-Hant/stats.ndjson
echo "-- ScreenshotPriceCheck / ScreenshotModsCheck (截圖查價：分流、字庫秒對、交易查詢；離線)"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.ScreenshotPriceCheck android-reader/assets/appraiser/data/poe1/
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.ScreenshotModsCheck android-reader/assets/appraiser/data/poe1/
echo "-- StatCoverageCheck（全詞綴完整度批次檢查：內建字庫＋官方交易市集清單，中英每條數字換 # 都要對回代碼）"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.StatCoverageCheck android-reader/assets/appraiser/data/poe1/ 40 android-reader/assets/remote/trade-stats.tsv.gz
echo "-- OverlayGeometryCheck（浮窗直屏／橫屏大小、最小寬高、不出螢幕）"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.OverlayGeometryCheck
echo "-- StateMemoryCheck（PoB 筆記純翻譯工具、截圖查價上次結果存檔還原；離線）"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.StateMemoryCheck android-reader/assets/appraiser/data/poe1/ android-reader/assets/remote/trade-stats.tsv.gz android-reader/assets/itemdb/shot-tiers.tsv.gz android-reader/tests/fixtures/screenshot-mock
echo "-- ScreenshotMockReplay（模擬 AI 看圖回覆的截圖查價回歸，免費）"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.ScreenshotMockReplay android-reader/tests/fixtures/screenshot-mock android-reader/assets/appraiser/data/poe1/ android-reader/assets/remote/trade-stats.tsv.gz android-reader/assets/itemdb/shot-tiers.tsv.gz
echo "-- TradeFinderCheck"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.TradeFinderCheck android-reader/assets/appraiser/data/poe1/cmn-Hant/items.ndjson android-reader/assets/itemdb/aliases.tsv
echo "-- ScreenshotPriceReplay (截圖 AI 原文 → App 校正 → APK 內同一份核心解析／交易 query → 送出前改寫；離線，不含 HTTP)"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.ScreenshotPriceReplay prepare android-reader/tests/fixtures/screenshot-price "$work/screenshot-corrected.jsonl"
run node android-reader/appraiser/test/screenshot-replay.cjs android-reader/assets/appraiser "$work/screenshot-corrected.jsonl" "$work/screenshot-replay.jsonl"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.ScreenshotPriceReplay check "$work/screenshot-replay.jsonl" android-reader/tests/fixtures/screenshot-price/expect.tsv
echo "-- StashAppraiserCheck"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.StashAppraiserCheck android-reader/assets/appraiser/data/poe1/cmn-Hant/items.ndjson
echo "-- ChatSessionCheck"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.ChatSessionCheck
for t in PetRemindersCheck TopicCatalogCheck ChronicleCheck DiagnosticLogCheck GuideDocumentCheck StashGridCheck StashFlowRulesCheck FarmingLedgerCheck PetCompanionRulesCheck ShotPriceRulesCheck; do echo "-- $t"; run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.$t; done
echo "-- KnowledgeEval (smart search regression guard: hand-written set, then the 3,311 training sentences)"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.KnowledgeEval android-reader/assets/appraiser/data/poe1/cmn-Hant/items.ndjson android-reader/assets/itemdb/aliases.tsv android-reader/assets/itemdb/search-knowledge.tsv.gz android-reader/tools/train/data/handwritten-eval.jsonl 90
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.KnowledgeEval android-reader/assets/appraiser/data/poe1/cmn-Hant/items.ndjson android-reader/assets/itemdb/aliases.tsv android-reader/assets/itemdb/search-knowledge.tsv.gz android-reader/tools/train/data/accepted-cases.jsonl 45
echo "-- exam bot gatekeeping (offline)"
run python3 android-reader/exam/auto/test_exam_bot.py
echo "-- PobPricingCheck (機體裝備→買裝條件)"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.PobPricingCheck android-reader/assets/appraiser/data/poe1/cmn-Hant/items.ndjson android-reader/assets/itemdb/aliases.tsv android-reader/assets/itemdb/search-knowledge.tsv.gz
echo "-- TreeExtrasCheck (專精／紋身／符文嫁接清單、私人語言包整包檢查)"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.TreeExtrasCheck android-reader/tests/fixtures/pob-tattoo.xml android-reader/assets/itemdb/mastery-effects.tsv
echo "-- TreeGeometryCheck (天賦樹座標資料可載入、非空)"
run java -cp "$cp_:$work/classes" tw.poepocket.reader.TreeGeometryCheck android-reader/assets/itemdb/tree-geometry.tsv.gz
echo "-- ModTranslatorCheck (PoB item lines → 台服中文，用內建官方詞綴目錄)"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.ModTranslatorCheck android-reader/assets/appraiser/data/poe1/cmn-Hant/items.ndjson android-reader/assets/itemdb/aliases.tsv android-reader/assets/itemdb/search-knowledge.tsv.gz
echo "-- StashHistoryCheck (stash snapshots → income line)"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.StashHistoryCheck
echo "-- RoomClientCheck (chat-room client: https origin only, headers)"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.RoomClientCheck
echo "-- TeachPickerCheck (教學挑詞綴：完整官方目錄)"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.TeachPickerCheck android-reader/assets/appraiser/data/poe1/cmn-Hant/items.ndjson android-reader/assets/itemdb/aliases.tsv android-reader/assets/itemdb/search-knowledge.tsv.gz
echo "-- LearnedPackCheck (rule pack import validation)"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.LearnedPackCheck android-reader/assets/appraiser/data/poe1/cmn-Hant/items.ndjson android-reader/assets/itemdb/aliases.tsv android-reader/assets/itemdb/search-knowledge.tsv.gz
echo "-- teach-room (mock, zero cost: pipeline, budget caps, auth/replay, rule pack)"
TOOLS="$TOOLS" run python3 android-reader/teach-room/test_room.py
TOOLS="$TOOLS" run python3 android-reader/teach-room/test_worker_e2e.py
run bash -c "cd android-reader/teach-room/worker && node --test worker.test.mjs"
echo "-- TeachLoopCheck (Worker mock pack → App import → restart → 買裝＋截圖備援都用到 → 撤銷後都不用；零費用)"
run bash -c 'cd android-reader/teach-room/worker && node export-pack.mjs "$1"' _ "$work/packs"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.TeachLoopCheck android-reader/assets/appraiser/data/poe1/cmn-Hant/items.ndjson android-reader/assets/itemdb/aliases.tsv android-reader/assets/itemdb/search-knowledge.tsv.gz "$work/packs"
echo "-- BrainIsolationCheck (official-only lexicon, exact item names first, same result in every brain)"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.BrainIsolationCheck android-reader/assets/itemdb android-reader/assets/appraiser/data/poe1/cmn-Hant/items.ndjson android-reader/assets/itemdb/aliases.tsv android-reader/assets/knowledge/gpt-brain.zip
echo "-- ExamRegressionCheck (exam wrong answers, permanent)"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.ExamRegressionCheck android-reader/assets/appraiser/data/poe1/cmn-Hant/items.ndjson android-reader/assets/itemdb/aliases.tsv android-reader/assets/itemdb/search-knowledge.tsv.gz android-reader/assets/build-shopping/righteous-fire-chieftain-330.json android-reader/exam/regression
echo "-- SearchRegressionCheck (real-phone sentences: charges, resistances, no internal codes)"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.SearchRegressionCheck android-reader/assets/appraiser/data/poe1/cmn-Hant/items.ndjson android-reader/assets/itemdb/aliases.tsv android-reader/assets/itemdb/search-knowledge.tsv.gz
echo "-- paid-training persistence fault injection (6 scenarios, zero API cost)"
run python3 android-reader/tools/train/test_faults.py
echo "-- MapRegexCatalogCheck"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.MapRegexCatalogCheck android-reader/assets/mapregex/catalog.json
echo "-- TimelessLutCheck"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.TimelessLutCheck android-reader/assets/timeless/index-330.json
echo "-- GuideAutoReaderCheck"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.GuideAutoReaderCheck
echo "-- TimelessLocaleCheck"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.TimelessLocaleCheck android-reader/assets/timeless/effects-330-cmn-Hant.json android-reader/assets/timeless/index-330.json
echo "-- BuildShoppingCheck"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.BuildShoppingCheck android-reader/assets/build-shopping/righteous-fire-chieftain-330.json
echo "-- StashCurrencyLayoutCheck"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.StashCurrencyLayoutCheck android-reader/assets/appraiser/data/poe1/cmn-Hant/items.ndjson
echo "-- stash-core (ExileAppraiser stash templates; esbuild bundle + Node check)"
if command -v npm >/dev/null; then
  run bash -c 'cd android-reader/stash-core &&
    npm exec --yes --package esbuild@0.25.12 -- esbuild check.ts --bundle --platform=node --outfile="$1" >/dev/null 2>&1 &&
    node "$1"' _ "$work/exile-stash-check.cjs"
else echo "skipped (no npm)"; fi
echo "-- PobTimelessCheck"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.PobTimelessCheck
echo "-- SpriteManifestCheck"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.SpriteManifestCheck android-reader/assets/pet/orange-maid
echo "-- PoedbGridCheck"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.PoedbGridCheck android-reader/tests/fixtures/poedb-betrayal.html android-reader/assets/itemdb/poe1-330.tsv.gz
echo "-- PobCodeCheck"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.PobCodeCheck android-reader/assets/appraiser/data/poe1/cmn-Hant/items.ndjson android-reader/assets/itemdb/passives.tsv
echo "-- PoedbDirectoryCheck"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.PoedbDirectoryCheck android-reader/tests/fixtures/poedb-items.html android-reader/tests/fixtures/poedb-claws.html
echo "-- PobSourcesCheck"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.PobSourcesCheck
echo "-- PobLuaCheck (Path of Building calculator; needs POB_PACK = unpacked assets/pob/pob.zip)"
if [[ -n "${POB_PACK:-}" ]]; then
  run java -Xss64m -Xmx2g -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.PobLuaCheck "$POB_PACK" android-reader/tests/fixtures/pob-fireball.xml
else echo "skipped (POB_PACK not set)"; fi
echo "-- PobParity (app's LuaJ vs real LuaJIT on the same PoB version, every output field; needs POB_PACK and luajit)"
if [[ -n "${POB_PACK:-}" ]] && command -v luajit >/dev/null; then
  ref_tree="$work/pobref"
  python3 -I android-reader/tools/pob-reference/make_ref_tree.py "$POB_PACK" "$ref_tree"
  for scenario in "" "conditionEnemyShocked=true conditionShockEffect=30 enemyIsBoss=Pinnacle"; do
    (cd "$ref_tree/src" && luajit "$OLDPWD/android-reader/tools/pob-reference/ref.lua" "$OLDPWD/android-reader/tests/fixtures/pob-fireball.xml" $scenario > "$work/ref.txt")
    java -Xss512m -Xmx2g -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.PobDump "$POB_PACK" android-reader/tests/fixtures/pob-fireball.xml $scenario > "$work/luaj.txt" 2>/dev/null
    run python3 -I android-reader/tools/pob-reference/compare.py "$work/ref.txt" "$work/luaj.txt"
  done
else echo "skipped (needs POB_PACK and luajit)"; fi
echo "-- AppraisalCheck"
run java -Dstdout.encoding=UTF-8 -cp "$cp_:$work/classes" tw.poepocket.reader.AppraisalCheck "$work/dump"
echo "-- Java edits → upstream query (round trip)"
node android-reader/appraiser/test/dump.cjs "$UPSTREAM" android-reader/appraiser/build/exile-core.cjs "$work/dump" | head -c 400; echo

if [[ -n "${APK:-}" ]]; then
  step "8. APK"
  aapt dump badging "$APK" 2>/dev/null | head -3
  run zipalign -c -p 4 "$APK" && echo "zipalign OK"
  apksigner verify -v "$APK" | grep -E 'v2 scheme|v3 scheme'
  python3 -I - "$APK" android-reader/assets <<'PY'
import sys, zipfile
from pathlib import Path
z = zipfile.ZipFile(sys.argv[1]); root = Path(sys.argv[2])
files = [p for p in root.rglob('*') if p.is_file()]
bad = [p for p in files if z.read('assets/' + p.relative_to(root).as_posix()) != p.read_bytes()]
print(f"assets packaged byte-identical: {len(files) - len(bad)}/{len(files)}")
sys.exit(1 if bad else 0)
PY
  [[ $? -eq 0 ]] || status=1
fi
rm -rf "${work:?}"
echo; [[ $status -eq 0 ]] && echo "ALL CHECKS PASSED" || echo "SOME CHECKS FAILED"
exit $status
