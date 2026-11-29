# POE1 3.30 上游資源差集與採用

2026-11-27，基線 `cc72037b4c1beb727cd227d5b26656caadfdda48`、格式 2 handoff.15，catalog SHA-256 `1c10ff6439fa655edc476aa68f75b7e4be00123cc0dc0ad23520658220417eda`。依 [失敗驅動指導](https://github.com/asd8534140/exile-reader/pull/40#issuecomment-7220602309) 和 [現成成果優先指導](https://github.com/asd8534140/exile-reader/pull/40#issuecomment-7221280230)。

實際取得兩份詞彙表 HTML、八份原始碼封存、PriceCheck 版本清單與五份資料資產，以及 RePoE fork 基底 JSON。下列 GitHub 版本均為下載固定提交。

- [JIRPOS/PathOfPriceCheck-Data](https://github.com/JIRPOS/PathOfPriceCheck-Data/tree/d753af70fe1c5c15c2891d10a2e50a147247387e)
- [gw1108/PathOfExile_Translated](https://github.com/gw1108/PathOfExile_Translated/tree/ab5c6a714462f1a6428dad7270f7c8822acf3994)
- [Hsiung-Shao/poe-market-zh](https://github.com/Hsiung-Shao/poe-market-zh/tree/65ca56977b713c17b6129b51c12d685ea217f57f)
- [brather1ng/RePoE](https://github.com/brather1ng/RePoE/tree/8023a1d696dbddc836c05ac3fcedd072da1767d2)
- [repoe-fork/repoe](https://github.com/repoe-fork/repoe/tree/3cb0a0f56532dcf4392748d23343d81f7c65ae98)
- [rChinnnn/rchin-poe-trade](https://github.com/rChinnnn/rchin-poe-trade/tree/19aca65961ef999af98d2db537e464807cc91bea)
- [SnosMe/awakened-poe-trade](https://github.com/SnosMe/awakened-poe-trade/tree/3942f3de78eea4e28bd8b8703720a4d78b5e3a5f)
- [veiset/poe.re](https://github.com/veiset/poe.re/tree/ee6eadc21d9a778c272c580f8f8775ccd8ff9e25)

| 來源 | 實際比對與決策 |
| --- | --- |
| 編年史 Glossary、PoE Wiki Community Shorthand | 編年史 97 行。43 行單一連結命中官方雙語配對，6 個原字串已收錄。37 個轉換至待審 JSON（31 寶石、4 物品、1 傳奇、1 基底）。Wiki 擷取 194 個定義標籤，8 個與現有 terms 字串相同。兩頁標示 CC BY-NC-SA 3.0。連結對證只驗證遊戲物品或技能的身分。未匯入術語資料集，待用途、歧義和再發布條件核對。 |
| PathOfPriceCheck-Data | 3.30.0.4.3，`20261127.407`、英語 schema 1。已驗 SHA-256 的 JSON／NDJSON 包含 6,257 件物品、393 筆生成池、1,420 筆傳奇群組。18,451 個交易 ID 有 18,450 已在鎖定國際服、17,947 也在台服，1 個差集待雙服官方核對。lexicon 聚焦物品狀態。MIT 適用程式碼，生成資料見上游獨立文件。 |
| PathOfExile_Translated、RePoE | 5,177 個共同 Metadata 路徑產生 4,454 對去重名稱，3,352 對已在本庫有精確對應，1,102 對待按交易項目、版本與譯名檢查。RePoE 維護版的 5,670 基底路徑包含上述 5,177 個，共同上游不能算獨立證據。原版版本較舊。MIT 工具可重用，生成資料權利另列。內部路徑不等於交易 Stat ID。 |
| poe-market-zh | GGPK 字典為 3.30.0.1。34,486 對去重詞綴文字，7,752 對與共用官方 ID 的雙服文字精確吻合。26,734 對無同一精確文字對應，含占位符與非交易詞條。MIT 的 `page/stat-search.js` 已有 token AND 與緊湊子序列，可作候選召回差分。DOM/Vue 接線、翻譯資料、交易編譯分開。上游明示 `data/` 非 MIT。 |
| rChin、Awakened PoE Trade、poe.re | 下載 rChin GPL-3.0 的台服／國際服剪貼簿解析、Awakened MIT 雙語 NDJSON 及 poe.re AGPL 商店物品 regex。Awakened 衍生資料已由 ExileAppraiser 橋接，poe.re 的資料另有條款。此次未發現與自由原句、雙服交易 ID、Android 離線和現有驗收都相容的可直接取代版本。 |

[流亡編年史 Glossary](https://poedb.tw/tw/Glossary) · [PoE Wiki Community Shorthand](https://www.poewiki.net/wiki/Community_shorthand) · [PathOfPriceCheck 資料授權](https://github.com/JIRPOS/PathOfPriceCheck-Data/blob/d753af70fe1c5c15c2891d10a2e50a147247387e/DATA-LICENSE.md)

## 實際採用與驗證

編年史與台服交易教學交叉印證 `nS` 為總洞數，`nL` 為連線數。沿用既有比較、類別範圍及白洞規則，接入鎖定雙服官方 `socket_filters.sockets`，與 `socket_filters.links` 分欄。整句歧義保留原文。 [台服玩家交易教學](https://forum.gamer.com.tw/Co.php?bsn=18966&sn=406114)

四個新合成複合需求的離線完整預覽 0/4→4/4，四個合成負例均拒答。公開玩家原句摘錄新增正確保留 `6S`，連線範圍與缺少基底仍待確認。該摘錄是來源印證和部分解析測試，獨立玩家盲測尚缺。兩份既有測試共 31 案，完整預覽 17/17、拒答 14/14、錯配 0。未送出真實查詢，生成合法性與 Android 一秒目標另列。

使用 `upstream_resource_diff.py <downloads> <catalog.sqlite> --private-staging <output.json>` 重現差集與私下 staging；`upstream-resource-evidence.json` 保存統計。解析前後證據見 `../semantic-composite/socket-shorthand-evidence.json`。解析器版本為本紀錄所在提交。此次只有程式規則改動，沿用格式 2 handoff.15 完整包與舊回滾包。下一批先補獨立原句標註，再比較已取得的 MIT 子序列候選與既有 n-gram。