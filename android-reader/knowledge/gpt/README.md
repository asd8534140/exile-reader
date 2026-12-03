# 換腦行動 · GPT 搜尋知識庫

版本 `gpt-2026.11.26.1`。以 v1.27.2 的 `ff69740a98a7aedf579a598deac757500a41e958` 快照為基礎。這個目錄包含可裝載的增量詞庫、別名及複合條件資料、驗證程式和測試結果。App 介面由小克後續串接。

## 資料及來源

- 原始 `assets/itemdb/search-knowledge.tsv.gz`、`stat-catalog.tsv.gz`、`aliases.tsv`、台服及國際服 `items.ndjson`、`stats.ndjson` 留在原路徑。Git 歷史保留固定版本。GPT 版把原始詞庫解壓後的全部位元組放在前段，再接 `stat-delta.tsv`。原有行序、權重、同詞多義、基底、傳奇、玩家教學詞及導購流程沿用原資料和核心。
- `stat-seeds.tsv` 是 GPT 手工整理的候選詞。每個新增 ID 必須同時存在於既有詞綴目錄、台服與國際服 POE1 交易快照。雙語快照來自專案現有 [ExileAppraiser v0.3.13](https://github.com/Hsiung-Shao/exile-appraiser/tree/v0.3.13/data/poe1)，對應 POE1 [官方交易詞綴表](https://www.pathofexile.com/api/trade/data/stats)及[物品表](https://www.pathofexile.com/api/trade/data/items)。測試使用固定快照，沒有送查價請求。
- `term-delta.tsv` 帶有類型、別名、目標、繁中正式名和適用說明。基底、傳奇及通貨目標須存在於雙語官方來源快照。流派及製裝情境是詞彙說明，由類型欄位區分。它們不會自動增加任何交易條件。
- `compound-seeds.tsv` 定義明示「各」「各自」「分別」「each」時可展開的逐項條件。以相同解析核心輸出數值和交易 JSON。原有總抗性語意照原資料處理。
- `conflicts.tsv` 紀錄同義重複、既有詞衝突、只在明示逐項時啟用的句型，以及解析行為衝突。被攔下的候選仍保存在種子或驗證衝突表中。重新建版本時需重跑證據再啟用。
- `manifest.json` 記錄來源 Git blob、內容 SHA-256 和增量雜湊。驗證所用的解壓後原詞庫取自 [v1.27.2 的成功建置](https://github.com/asd8534140/exile-reader/actions/runs/45810197194) 的已校驗 artifact。詞庫在 repo 的 gzip blob SHA 由 GitHub 的 pinned ref 確認。

## 重跑驗收

在完整 Git checkout 內設定 `TOOLS` 指向現有考試程式使用的 `android-build-tools`，執行 `bash android-reader/knowledge/gpt/verify.sh /tmp/gpt-brain-verification`。程序產生完整 GPT 詞庫，逐檔比對已追蹤增量、跑同一份 App `ExamRunner`、列出雙腦交易 JSON 及基底辨識結果。兩個腦使用同一版本的 `TradeFinder.parse`、`TradeFinder.request`、`BuildShopping`，在單一 JVM 中按順序裝載。

基底辨識包含兩種情境。裸名稱 A/B 用於確認既有含義和交易 JSON 同樣保留。明示「基底＋名稱」用於精確尋找同名類別或繁中短名基底，透過原本已支援的正式英文查詢詞送進核心，仍依伺服器輸出正式的繁中或英文 `query.type`。單一「胸甲」可繼續當類別。

## 交接契約

1. 選到小克腦時，把 App 的原詞庫交給共用核心。選 GPT 腦時，對通過雜湊的原詞庫套用增量，一般搜尋調用 `BrainText.parse` 把有類型的詞交給同一個核心，既有導購仍先判斷。保留使用者輸入及本機自學資料。
2. 雙腦模式分別顯示最終交易 JSON、剩字、歧義和送出狀態。現版 `SearchKnowledge` 為可變靜態狀態，應以不可變快照或序列化裝載執行，避免同時比較時混用兩套資料。比較時只產生預覽，使用者選擇後才送出查價。
3. 初次加入切換能力後，換腦和更新以本機資料匯入及切換完成，無須重裝 APK。每個腦各自保存目前和上一個版本，驗證 schema、檔案雜湊和適用快照再原子切換，資料不符時保留現行版本並可還原。
4. 預設離線。知識庫載入、比較及解析不得呼叫付費 AI。商店查價維持既有的手動送出流程。

## 更新紀錄

- `gpt-2026.11.26.1`，建立可重現的第一版。加入雙語別名、裝備俗稱、常見錯字、基底明示查詢、逐項數值語意、流派及製裝詞彙，建立完整 A/B 回歸。

這版新增 957 筆。其中 349 筆是 88 個已存在官方詞綴的新增叫法，357 筆是基底及傳奇裝備別名，47 筆是通貨別名，15 筆是逐項複合詞，189 筆是流派及製裝情境。保留原本 111,053 條搜尋詞庫資料、7,056 條詞綴目錄、4,708 條物品／主題別名及交易物品資料。完整驗收見 [驗收報告](evidence/README.md)。
