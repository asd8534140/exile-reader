# 完整版 PoB：功能對照表與可行性（Issue #9）

基準：PoB Community Fork commit `5606cc64`（2026-11-24），原始碼 `src/` 共約 9.3 萬行 Lua，79 個 Classes、36 個 Modules。
App 目前：分享碼／網址讀取、原生手機介面顯示天賦／技能／裝備／筆記、PoB **原版計算核心**（LuaJ，`HeadlessWrapper.lua`）算 DPS 與防禦，勾 27 個狀態。
計算結果不由 AI 產生；完整版也不用 AI 取代計算。

## 功能對照
| PoB 功能 | 原始碼（行數） | App 現況 | 完整移植要做的事 |
|---|---|---|---|
| 計算核心 | Calc*.lua、ModParser、ModDB／ModList（約 3.1 萬） | 已用原版 Lua 跑（LuaJ）；真實角色對桌面存檔：生命／護盾／抗性／暴擊完全一致，DPS 差 0.9% | 建比對題庫，與真 LuaJIT 逐欄位對照；找出 0.9% 差異來源 |
| 建置檔／多配置 | Build（2822）、BuildSetService、ItemSet／SkillsSet／ConfigSet／PassiveSpec 清單 | 讀、顯示多配置，不存檔 | 存檔／另存／配置切換／新增刪除 |
| 天賦樹 | TreeTab（2891）、PassiveTreeView（1871）、PassiveSpec（2553）、PassiveTree（1109）、Mastery | 文字清單與差異 | 樹畫面、點選／搜尋／路徑、昇華、母題、珠寶插槽、版本切換 |
| 技能 | SkillsTab（1559）、GemSelectControl、SkillListControl | 文字顯示 | 寶石／輔助／等級品質／技能組／切主技能 |
| 裝備 | ItemsTab（5248）、Item（2777）、ItemDB／Notable／Mod 瀏覽、Craft | 文字顯示 | 全部編輯、貼上物品文字、詞綴製作、資料庫、物品組 |
| 設定 | ConfigTab（1400）、ConfigOptions（2410）、ConfigVisibility | 27 個勾選＋敵人類型 | 全部設定項、條件顯示、設定組 |
| 計算頁 | CalcsTab、CalcSections（2647）、CalcBreakdown | 19 個輸出數字 | 全部欄位與拆解、點開看來源 |
| 比較 | CompareTab（5037）、CompareEntry、Power report | 無 | 全部 |
| 匯入 | ImportTab（1946）、PoEAPI（OAuth）、BuildSiteTools | 分享碼／網址（pobb.in、poe.ninja、Pastebin…） | 官方角色匯入（見下） |
| 交易查詢 | TradeQuery／Generator／Requests／RateLimiter | 無（幫我買是 App 自己的） | 評估 |
| 永恆珠寶 | DataLegionLookUpTableHelper＋`Data/TimelessJewelData`（170 MB） | 偵測到就不顯示 DPS（v1.25.1） | 決定是否內建／下載 |
| 筆記、隊伍、提示框、復原 | NotesTab、PartyTab、Tooltip*、UndoHandler | 筆記顯示 | 全部 |
| 控制項與繪圖 | Controls 約 35 個，全部呼叫 SimpleGraphic | 無（App 用原生元件） | 見「路線」 |

## 路線（核心問題：LuaJ 夠不夠）
PoB 的畫面是 Lua 寫的，全部經由 `SimpleGraphic` 的約 40 個函式輸出（`_SimpleGraphic.def.lua`：DrawImage／DrawImageQuad／DrawString／SetDrawColor／SetViewport／GetCursorPos／IsKeyDown／NewImageHandle／Inflate／Deflate／LaunchSubScript／NewFileSearch…）。
所以「完整移植、功能與電腦版一致」最直接的做法不是重寫介面，而是**用 Java 實作這個 SimpleGraphic**（Canvas／OpenGL ES 畫圖、觸控轉滑鼠、Android 字型、Inflater、HttpURLConnection、BitmapFactory 解 webp／png），直接跑 PoB 原本的 Lua 介面與邏輯。
已確認的事實（來自原始碼）：
- 沒有使用 `ffi`（LuaJ 不會卡在這裡）。
- 需要自備 Java 版的：zlib（Inflate／Deflate）、HTTP（原版是 lcurl）、檔案搜尋、webp 解碼（Android 內建）、`lua-utf8`（目前是簡易 shim）、`LaunchSubScript`（子執行緒，用另一個 LuaJ Globals）。`re2`、`lzip`、`socket` 的用途待逐一確認。
- 一個天賦樹版本的圖片約 14 MB（3_30 與 3_30_ruthless 各一份）；全部版本 579 MB，不可能全內建，需要選版本或下載。
未確認、必須在手機上量的（這個環境只有電腦，量出來沒意義）：
- LuaJ 跑 PoB 介面每幀的時間（天賦樹一次畫上千個節點）、冷啟動、峰值記憶體。
- 與 pob-web（Emscripten Lua 5.2 WASM，WebView 內執行）相比哪個在手機上更順。
**因此第一步是做一個可量測的原型，而不是先承諾架構。**

## 階段
1. **對照基準（電腦，免費）— 已完成第一批**：`tools/pob-reference/` 用真 LuaJIT 跑同版本（`5606cc64`）PoB，與 App 的 LuaJ 逐欄位比對 `mainOutput` 全部數值欄位（火球範例 723 欄、真實角色 753 欄），4 個情境（基本、感電 30%＋巔峰頭目、冰緩＋暴擊球＋猛攻）**0 個差異**，已納入 run-checks／CI（`PobParity`）。結論：LuaJ 的計算與 LuaJIT 一致；先前與桌面存檔差 0.9% 不是 LuaJ 造成的（可能是存檔後 PoB 版本或資料不同）。限制：參考測試和 LuaJ 共用同一份改寫後的 Lua（`?.`、`..=` 語法改寫，因為桌面 PoB 的 LuaJIT 是修改版），所以這部分語法改寫並非獨立驗證；永恆珠寶資料尚未納入。下一批題庫：不同職業、輔助／觸發／召喚／毒／持續傷害、更多設定。
2. **SimpleGraphic 原型（Android）**：只實作畫面出得來的最小集合，跑 PoB 的 Main 畫面，量測每幀時間、冷啟動、峰值 RAM；同時評估 pob-web WASM。結果寫進 Issue #9，決定核心路線。
3. **介面**：pobb.in 風格（下拉選單、自訂數值顯示）放在原生層，包住 PoB 的資料與計算，而不是模仿它的 Lua 介面；與 ChatGPT 的規格對齊。
4. **匯入官方角色**：PoB 目前的官方匯入走 pathofexile.com 的 OAuth（`PoEAPI.lua`，本機 socket 收回呼，60 秒計時），realm 只有 PC／Xbox／Sony；**台服不在 PoB 的 realm 清單內**，是否有可用的官方介面尚未研究，不假設。手機上要改用 App 內瀏覽器／深層連結收回呼。
5. 逐項補齊上表功能，每階段用比對題庫驗證。

## 不做
- 不用 AI 代替計算核心。
- 不用簡化公式冒充 PoB 結果。
- 不繞 Cloudflare、不要求使用者提供 POESESSID。
