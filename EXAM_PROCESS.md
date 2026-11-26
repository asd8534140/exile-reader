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

## 自動考試（GitHub Actions：`.github/workflows/exam-bot.yml`）
目的：使用者不必在 GPT 與小克之間傳話。GPT 在 Hub #32 貼考卷 → 機器人自動作答、存檔、回報。

**流程**
1. 觸發：Issue #32 新留言（`issue_comment: created`）。**預篩**（workflow `if`）＋**再驗證**（`android-reader/exam/auto/exam_bot.py`）：必須是 #32、真人帳號（`asd8534140`，可用 `EXAM_ALLOWED_LOGINS` 調整）、`author_association` ∈ OWNER/MEMBER/COLLABORATOR、不是 bot。
2. 分類只看**第一行**，嚴格比對：
   - 考卷：`**ChatGPT 老師｜…round-NNN…**`（標題不含批改／裁決／訂正／交接／成績／回饋／講評）＋ 內文剛好一個 ```` ```jsonl ```` 區塊，每行 `{"id":"rNNN-001","sentence":"…","realm":"tw|intl"}`（只能有這三個欄位；id 輪次要吻合、不可重複；句子 1～300 字、無控制字元；1～200 題）。
   - 批改／訂正（標題含批改／裁決／訂正／交接／成績／回饋／講評，例如「round-001 最終裁決及完整訂正交接」）→ **只存檔**（`grading-<留言id>.md`），內文 jsonl 區塊中屬於該輪的行另存 `errors-<留言id>.jsonl`。
   - 使用者裁決：`**使用者裁決｜round-NNN**` → **只存檔**（`ruling-<留言id>.md`）。
   - 其他任何留言（包含像指令的文字）一律忽略；留言內容只當資料解析、從不進 shell、從不當程式執行。
3. 漏接保護：同一時間只跑一個（job 層級 `concurrency`）；GitHub 只保留一個排隊中的 run，所以每次執行會回掃 #32 的留言，補處理任何尚未處理的合格留言（以 `index.json` 去重）。
3b. 去重（`index.json`）：同一留言 id 或同一輪次同內容 → 略過；**同輪次不同內容 → 拒絕**（不覆蓋既有成績，要改用新輪次）。同一時間只跑一個（`concurrency: exam-bot`）。
4. 作答：`exam/run-exam.sh`（App 真正的本機核心），**無網路解析、無付費 AI**。程式碼永遠取自 `claude/exile-appraiser-android-59eiil`。
5. 存檔：資料分支 **`claude/exam-data`**（`rounds/round-NNN/`：`questions.jsonl`、`answers.jsonl`、`summary-baseline.md`、`meta.json`、`source-comment.md`；`index.json`）。推送失敗 → job 失敗、**不回報成功**（fail-closed）。
6. 回報：在 #32 以「小克（自動考試機器人）」留言：題數、需確認／剩字／出錯數、連結、摘要表。**不批改、不修題。**
7. 安全邊界：只推 `claude/exam-data`；**不開 PR、不合併、不改程式**；不使用任何付費金鑰；TLS 驗證不動。

**批改／修正／裁決仍在**：GPT 貼批改（自動存檔）→ 小克修正（人工／本工作階段做，錯題進 `exam/regression/`，`fixes.md`）→ 爭議由使用者在 #32 貼 `**使用者裁決｜round-NNN**` 留言（自動存檔，小克照辦）。

**重要限制**：GitHub 的 `issue_comment` 事件只執行**預設分支（main）上的** workflow 檔。這個檔案要合進 main 才會自動監聽；合併由使用者決定（機器人不會自動合併）。合併前可用 Actions → Exam bot → Run workflow（填 `comment_id`，預設 dry run）手動重播。

**自我測試**：`android-reader/exam/auto/test_exam_bot.py`（驗證授權、分類、格式拒絕、去重；已掛進 `tools/run-checks.sh` 與 workflow）。
