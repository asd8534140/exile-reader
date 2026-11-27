# Android PoB 3.30 繁體中文語言包｜資源盤點與格式確認

狀態：盤點完成，載入契約待小克回覆，正式製作待圖片版與基本操作實機驗收。本文件是第 0 階段交接，日期為 2026-11-27（台灣）。

## Android 版本與字串入口

依 [小克在 Hub #32 的技術回覆](https://github.com/asd8534140/exile-reader/issues/32#issuecomment-7209321743)，Android arm64 版使用 rusty-path-of-building、LuaJIT 與 wgpu。PoE1 上游鎖定 [PoB Community v2.69.0](https://github.com/PathOfBuildingCommunity/PathOfBuilding/releases/tag/v2.69.0)／`5606cc64fa9f15694e69001a52b90aa968d01a86`，預設天賦樹 3.30。小克規劃在 `DrawString`、`DrawStringWidth`、`DrawStringCursorIndex` 共用顯示文字轉換，並在啟動時載入 APK assets 內的語言包，未壓縮預算 ≤10 MB。載入器、Noto Sans TC 子集與實機測試由小克負責。原始 Lua、英文運算資料、詞綴解析和匯出識別碼維持原介面。

| 範圍 | 英文來源及對照方式 |
| --- | --- |
| 操作介面、按鈕、選單、設定 | `src/*.lua`、`src/Classes` 與 [Build.lua](https://github.com/PathOfBuildingCommunity/PathOfBuilding/blob/v2.69.0/src/Modules/Build.lua)。抽畫面可達的英文字串。已有鍵就保存原鍵，只有字面值時保存檔案、呼叫點與原文，行號僅供追溯。 |
| 傷害、防禦與配置 | `src/Modules`，例如 [ConfigOptions.lua](https://github.com/PathOfBuildingCommunity/PathOfBuilding/blob/v2.69.0/src/Modules/ConfigOptions.lua)。保存輸出欄位或設定鍵及顯示文本。遊戲機制使用台服用語，PoB 專有標籤用繁中功能描述並標記人工來源。 |
| 職業、昇華、主天賦與效果 | [3.30 tree.lua](https://github.com/PathOfBuildingCommunity/PathOfBuilding/blob/v2.69.0/src/TreeData/3_30/tree.lua)。節點以樹版本和節點 ID 配對，職業與昇華優先用其原始鍵，效果以屬性 ID 或帶編號的模板比對。節點同名時保留獨立識別。 |
| 技能及輔助寶石 | [Gems.lua](https://github.com/PathOfBuildingCommunity/PathOfBuilding/blob/v2.69.0/src/Data/Gems.lua) 與 `src/Data/Skills`。保留寶石資料鍵及 `gameId`、`variantId`、`grantedEffectId` 中實際存在的欄位。區分寶石名與它授予的技能。 |
| 裝備、基底、傳奇、詞綴 | `src/Data/Bases`、`src/Data/Uniques`、`src/Data/Mods*.lua` 等。保留可驗證的原始資料鍵。交易 Stat ID 與 PoB 屬性／詞綴 ID 各自保存，有證據才建對照。同名傳奇須核對基底、版本及原始資料。 |
| 動態文字 | 抽取實際傳入繪製 API 的字串與 Lua 格式呼叫點。依實際輸出辨識數值、色碼與換行，記錄變數用途與索引。 |

## 可重用資源與授權盤點

| 來源 | 可重用範圍與已知條件 |
| --- | --- |
| [PoB Community v2.69.0 授權](https://github.com/PathOfBuildingCommunity/PathOfBuilding/blob/v2.69.0/LICENSE.md) | 上游 PoB 程式碼採 MIT，第三方元件另列。英文介面字串可從鎖定版擷取並保留來源。遊戲資料需依原始權利處理，例如 `Gems.lua` 明列 GGG 著作權。 |
| [PobTools-zh 格式文件](https://github.com/Hsiung-Shao/PobTools-zh/blob/main/docs/TRANSLATING.en.md)・[繁中字典清單](https://github.com/Hsiung-Shao/PobTools-zh/blob/main/pob-zh-engine/dist/Data/poe1/zh-rTW/meta.json)・[NOTICE](https://github.com/Hsiung-Shao/PobTools-zh/blob/main/NOTICE.md) | 已核對 PoE1 `zh-rTW` 有 UI、提示、詞綴、寶石、天賦、傳奇等字典清單，另有按 ID 的來源表。其 `entries` 和帶編號的佔位符適合轉換。專案原創程式碼採 MIT，NOTICE 明列官方遊戲來源的翻譯資料非 MIT。PoB 專用人工詞條需能查明權利和來源，才納入發行包。相容性以鎖定版實際字串與 ID 驗證，字典的 `version` 欄位本身不能代表 PoB 或遊戲版本。 |
| [台服官方條款](https://pathofexile.tw/legal/terms-of-use-and-privacy-policy)・[GGG 開發者文件](https://www.pathofexile.com/developer/docs/index) | 官方台服是遊戲用語首選，可用版本對應的官方名稱和既有雙服快照複核。端點可讀與資料可再散布是各自要核對的事項。 |
| [流亡編年史](https://poedb.tw/tw/Developer_API) | 可複核台服名稱、天賦與效果。頁尾標示 Wiki 內容一般採 CC BY-NC-SA 3.0，另有標示者依其標示。遊戲來源與個別頁面仍須核對，並保留來源及適用條件。 |
| [GPT 純淨腦交付報告](https://chatgpt.com/library?file_id=libfile_393ff06bb2a8819196e3cc314c688e51&account_id=personal)・[既有研究 PR #40](https://github.com/asd8534140/exile-reader/pull/40) | 既有報告證實雙服商品名稱、正式用語、Stat ID 與同 ID 替代文字可作比對候選。正式製作固定當時的唯讀交付版本，保留每筆上游來源、來源快照與別名性質。交易搜尋用的俗稱只可作搜尋別名。APK 發行資格沿用上游來源，不能從純淨腦交付格式推定。 |

## 建議的交接格式（待確認）

- 接受小克的框架。APK 採每類一份 UTF-8 JSON，`meta`、`exact`、`patterns`，地區標籤 `zh-Hant-TW`，保留英文回退。版本資訊至少含 PoE1、遊戲／樹版本、PoB 版本及 commit、語言包版本。PobTools 的 `zh-rTW` 是匯入來源標籤。
- 建置端保留可稽核對照，每列包含分類、英文、繁中、原始 ID 或呼叫點、來源與版本、權利狀態、覆核狀態。由同一份對照產生 Android JSON、未對應報告與譯文的 Unicode 字元清單，來源證據可放獨立交付檔以控制 APK 大小。
- `exact` 先採整句比對。若同一英文在兩個畫面語意不同，只有載入器能取得可靠 context 才啟用情境專用譯文。純文字掛鉤能取得的 context、重複鍵的規則，以及 assets 路徑和載入順序請小克確認。待確認項保留英文並列入報告。
- 單一數值可以沿用 `#`。多值模板建議沿用 PobTools 的 `{0}`、`{1}`，由 capture 索引搬運原字面。兩個以上無編號的 `#`，若來源不能證明對應順序，先標待確認。驗證索引、正負號、小數、千分位、百分比、括號範圍、倍率、換行與色碼附著的片段。Lua `%d`、`%.2f`、`%%` 等是原始格式規則，仍由原 Lua 格式化。
- 顯示、寬度、游標三個 API 應使用同一份最終繪製文字；請小克確認 `DrawStringCursorIndex` 回傳的位元組或字元座標如何與原字串對應。Notes、自訂名稱、匯入碼維持使用者原輸入。中文裝備貼上如需支援，另提供按基底、詞綴型別及辨識條件定位的反向對照，交由小克驗證解析。含多義的中文保留候選，單獨驗收。
- 未知詞與衝突匯出待確認清單。診斷需區分內建固定介面與使用者輸入，避免把 Notes、私有機體名稱或匯入內容寫入缺字報告。

## 正式製作順序與驗收

待 Hub #32 有圖片與基本操作實機通過的回報，且格式與載入方式定案，再依序交付：操作介面（頂欄、常用頁籤、按鈕、選單與設定）→ 計算、配置及提示 → 職業、昇華、天賦名稱與效果 → 技能和輔助寶石 → 裝備、基底、傳奇及詞綴。PoB 獨有文字先複查可授權重用的人工詞表，缺漏再進行少量人工覆核。以穩定 ID 與離線批次轉換重用既有資料。

首批以版本、來源、字串衝突、佔位符與字型覆蓋驗收。Android 實機驗證主要畫面的寬度、換行、游標、即時切換和英文回退。小克規劃用同一機體比對中英文全部約 750 個計算欄位，並檢查匯入匯出與詞綴解析。盤點時，r39 實機已能操作缺圖天賦樹，小克在 `c2ffb8f` 回報圖片包建置中。現階段成果是本文件和 Hub 交接。
