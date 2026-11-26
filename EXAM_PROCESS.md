# 智慧裝備搜尋「考試」流程（GPT 出題批改 × Claude 答題修正）

> 新工作階段必讀。目的：用 App **真正的本機解析核心**接受 GPT 出的題目，錯題變成永久回歸測試，全部存檔並備份到 GitHub。

## 角色
- **GPT（出題＋批改老師）**：在 Hub Issue #32 貼每輪 ~100 題（或 commit 到 `android-reader/exam/rounds/round-NNN/questions.jsonl`），之後貼批改結果。
- **Claude（小克，答題＋修正）**：只用 `exam/run-exam.sh` 產生答案；**禁止自行代答**、不手改答案檔、不針對單題硬編碼。

## 一輪的步驟
1. 讀 Hub #32 最新留言，取得題目。存成 `android-reader/exam/rounds/round-NNN/questions.jsonl`，每行
   `{"id":"rNNN-001","sentence":"…","realm":"tw|intl（可省略，預設 tw）"}`。
2. 執行：`TOOLS=<含 json.jar android-compile.jar jsoup.jar 的目錄> android-reader/exam/run-exam.sh NNN`
   → 產生 `round-NNN/answers.jsonl`。每題包含：`route`（smart-search／build-shopping）、`plan`（條件 id／label／min／max／not、基底、種類、傳奇、稀有度、連線、腐化、**leftover 未辨識文字**、`question` 待確認、`uncertain`、`needs_confirmation`、**`request` 實際交易 JSON**）、`request_other_realm`（另一個伺服器的 JSON）、`core_version`／`core_commit`。流派導購題會在 `options[]` 列出每個方案的 plan 與 JSON。
3. 把 answers 內容（或精簡版＋檔案連結）貼回 #32 給 GPT 批改；不要先看正解再調答案。
4. GPT 批改結果存成 `round-NNN/grading.md`（或 .jsonl）；錯題整理成 `round-NNN/errors.jsonl`。
5. 修正程式（規則通則，不得針對單句寫死）；每個錯題加進 **永久回歸** `android-reader/exam/regression/round-NNN.jsonl`（格式見 `tests/ExamRegressionCheck.java`：`expect` 是通則式期望：conditions 完全比對、base／category／unique／rarity／links／corrupted／leftover_empty／needs_confirmation／build_options）。
6. 修正紀錄寫 `round-NNN/fixes.md`（哪個檔案、為什麼、影響到哪些其他題）；`tools/run-checks.sh` 會跑 ExamRegressionCheck，全部通過才能提交。
7. 重跑同一輪確認；commit＋push 到 `claude/exile-appraiser-android-59eiil`（資料與程式都在 git 內，即 GitHub 備份）；在 #32 回報：輪次、版本、commit、答對／錯題數、修了什麼、剩什麼。
8. 需要新版 APK 才集中打包（workflow_dispatch publish=true kind=test）。

## 規則
- 不新增付費 API 支出、不重新訓練模型（預算帳本見 `tools/train/data/ledger.tsv`；累計 US$8.0907／30 為 2026-11-26 數字）。
- 不降低評分標準、不污染測試集（已出過的題進 regression；新一輪用新題）。
- TLS 驗證不得關閉。
- 資料位置：題目／答案／批改／錯題／修正都在 `android-reader/exam/rounds/round-NNN/`；永久回歸在 `android-reader/exam/regression/`。
- 核心入口：`tests/ExamRunner.java`（呼叫 `BuildShopping.match` → `TradeFinder.parse` → `TradeFinder.request`，與 App 的 `ReaderView.finder()` 同一路徑）。
- 詞庫：`assets/itemdb/search-knowledge.tsv.gz`、`stat-catalog.tsv.gz`、`aliases.tsv`、`assets/appraiser/data/poe1/cmn-Hant/items.ndjson`（基底／傳奇）；手挑別名在 `tools/train/curated-aliases.tsv`（重新匯出：`python3 tools/train/export_lexicon.py`）。
