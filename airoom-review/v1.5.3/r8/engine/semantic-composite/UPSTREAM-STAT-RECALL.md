# poe-market-zh 召回函式差分

基線解析器 `770a4251e0dedd263ee73ceb22e00f242599989a` 配對 handoff.15。直接以 Node 載入 [poe-market-zh 的 MIT 子序列評分純函式](https://github.com/Hsiung-Shao/poe-market-zh/blob/65ca56977b713c17b6129b51c12d685ea217f57f/page/stat-search.js)。用和原 n-gram 相同的台／國際服 STAT 候選名單執行，另以其每個 token 均須存在的條件補召回。測試不載入瀏覽器接線、翻譯資料或上游服務。

六個已知官方 ID 的開發片段，候選前五命中從 2/6 到 6/6。「移速」「最生」「最大 命」「mvspd」補回目標 ID。現成函式的候選掃描每個片段包含約 21 到 527 個命中。在 `incphys` 的 382 個候選中沒有充分的區域／全域取捨證據。否定和物品等級片段係風險探針，不能根據相似度轉成 STAT。本次沒有改動自動編譯能力。單次主機量測只作探索，未跑 Android、真實掛單或完整獨立玩家盲測。

現成方案適合當候選補召回。遷移前需在凍結的外部玩家原句及負例比較新增召回、同型錯配、最後正確搜尋率和延遲。即使進入候選階段，仍需通過原有正式 ID、數值、極性、作用域、來源及條件完整性檢查。這相當於替最薄弱的候選階段做可淘汰試驗，現有查價核心與資料版本都無須替換。

重現方式為 `probe_upstream_stat_recall.py <catalog.sqlite> <pinned poe-market-zh/page/stat-search.js>`。逐案證據見 `upstream-stat-recall-evidence.json`。另存上游資料核對點為 [PoE Wiki 修訂 1674494](https://www.poewiki.net/w/index.php?oldid=1674494)。PPC 唯一未在凍結國際服快照的 ID 為 `explicit.delirium_reward_labyrinth`，保持待驗，沒有新增到交易條件。
