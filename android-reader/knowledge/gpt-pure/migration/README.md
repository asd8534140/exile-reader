# 單一 GPT 知識庫遷移

依 [Hub #32 分工](https://github.com/asd8534140/exile-reader/issues/32#issuecomment-7194811681) 接續 PR #39。舊分支來源與內建資產參考均保存在 `work/gpt-pure-330-pre-single-brain`（`2740b49903d3d731b4455648bc6da41a5ec66fa3`）；小克另一個整合基準於 Hub 記載為 `ced166d8741832ae6cdc3ff89a76aec9458d90b4`。兩個基準的入口與解析載入路徑可能不同，合入前依目標分支逐項確認。

## 本批已變更

- 主頁的「GPT 知識庫」開啟 `PureBrainActivity`。PR #39 的雙腦 Activity、Android 註冊以及三種選擇的 UI 已移除。
- 知識庫匯入、查詢及回復仍走格式 2。診斷頁只顯示選用的 GPT 雜湊，停止讀取格式 1 資產。增加 `PureBrainStore.openActiveCatalog()` 唯讀介面；若未匯入或資料檔不可用，回傳失敗供 UI 明示。匯入頁和呼叫端共用同一 App process，避免多個 process 各自快取選用版本。
- 桌寵移除自訂圖片、圖片選取及解碼路徑。新程式不讀取舊 `desk_pet.custom`，也不讀取或刪除 `files/pet/custom-image` 或相簿檔。渲染回到使用者已選角色或原有內建後備角色。保留原有角色、內容包及泡泡、尺寸、透明度、工具列、陪伴、提醒。
- Android Java API 編譯通過；桌寵檢查確認 29 個既有動作、166 個原版小克動作及 8 條音軌。主機匯入、壞 ZIP 拒絕、更新和回復通過。真機升級、頭頂位置與查價尚未實測。

## 舊資料及相依性盤點

| 資料或入口 | 觀察到的路徑 | 合入時做法 |
| --- | --- | --- |
| 舊腦獨立更新 | `no_backup/brain_profiles/`、`brain_profiles` prefs、`knowledge/gpt-brain.zip`、`BrainEngine/BrainPack/BrainText` | 驗證獨立格式 2 後，針對確定的歷史檔與鍵逐項備份並停用。確認 Diagnostics 等不再依賴；舊格式不加入純淨腦的還原選單。 |
| 自學與使用者詞彙 | `learned_aliases`、`learned_terms` preferences，`AliasLearner`／`LearnedTerms` | 匯出並隔離，查價不讀取也不自動學習。只處理自己的 keys；保留其他使用者功能與資料。 |
| 舊內建詞庫及 fallback | `assets/itemdb/search-knowledge.tsv`、`SearchKnowledge`、`ReaderView` 起動載入、`TradeFinder` 詞彙讀取 | 小克先接入 GPT provider，改成匯入包缺失時明確提示。所有查價入口、診斷與 App 啟動路徑都需驗證；移除舊資產前先核對 OCR／官方 itemdb 是否共用同一瑣碎資料。 |
| 舊快取及驗收入口 | `BrainEngine` 的 profile 快取；不同分支有比較及競賽入口 | 新查價快取需跟 active catalog hash 綁定。匯入或回復後不沿用任何上一個 profile 的字典或結果。停用競賽入口與測試工作流程。 |
| 共用基礎及使用者資料 | 官方交易 ID、OCR 模型與基礎物品資料、收藏、查詢歷史、自訂相簿、桌寵資產 | 逐項驗證存留，不納入清除範圍。 |

## 交接給小克

1. 共用查價取得同一次 `openActiveCatalog()` 的唯讀 SQLite 快照並自行關閉。使用 `installedHash()` 判斷需重載，組合快取不得跨這個雜湊。先處理正式品名及基底，才讀已驗證別名和詞綴。只採用對應伺服器的官方 ID。 `stat_wordings` 是額外描述索引，同 ID 多個描述不可引入多條篩選； `entity_research`、`semantic_study` 為帶來源的結構資料。
2. 缺少或損壞時暫停該入口並提示匯入。還原只切換 GPT 版本，不能回到 Claude、AI 產生或共用舊字典。
3. 在裝有舊版資料的手機，以舊 prefs／詞庫輸入稽核、離線查價資料來源、更新與回復做端到端驗證。建立本機備份時保存版本和校驗，完整驗證後才清除明確列出的歷史詞庫路徑；改版失敗或備份失敗仍應保留舊檔，舊檔永遠不能當查價 fallback。
4. 確認小克接手那一支的三腦比較、AI 自學查價 UI、舊路徑與考試入口實際斷開，再移除已無依賴的格式 1 與 Claude 資產。PR #39 只移除自身舊 UI 和診斷載入，既有市場解析核心及受其使用的檔案留待此步，手機上的舊資料尚未遷移。

[原始碼回溯點](https://github.com/asd8534140/exile-reader/tree/work/gpt-pure-330-pre-single-brain)
