# PoB 匯入與傷害推算｜規劃（尚未實作）

## 目標
1. 匯入別人的 PoB：看流派的天賦點法、技能連結、裝備。
2. 匯入自己的 PoB：推算傷害與防禦，並比較改裝備前後的差異。

## 第一階段：匯入與查看（風險低）
- **輸入**：PoB 分享碼（Base64 URL + zlib 壓縮的 XML），或 pobb.in／pastebin／poe.ninja 的建構連結。
- **解碼**：Java 內建 Base64 與 Inflater 就能解，不需要額外函式庫。
- **XML 內容**：
  - `<Tree>`：天賦節點 ID、星團珠寶
  - `<Skills>`：技能群組與連結
  - `<Items>`：每件裝備的完整物品文字，格式和遊戲 Ctrl+C 相同
  - `<Config>`：情境設定
- **天賦樹**：用 GGG 官方 3.30 天賦樹資料畫在畫布上（可縮放、拖動）；節點名稱用繁中資料，PoB／流亡鑑價的雙語資料可以對照。
- **加分功能**：PoB 裡每件裝備的文字可以直接丟進現有的流亡鑑價查價核心，算出「這套裝備的市價」。

## 第二階段：傷害／防禦推算（風險高，先做可行性驗證）
PoB 的計算引擎是 Lua 寫的（ModParser、CalcOffence、CalcDefence 等，加上數百 MB 的資料），自己重寫不實際。可行的做法：

| 做法 | 優點 | 風險 |
|---|---|---|
| A. 在 Android 上用 LuaJ（純 Java 的 Lua）跑 PoB 官方的 `HeadlessWrapper.lua` | 完全離線、結果跟 PoB 一致 | PoB 依賴 LuaJIT 的 bit 運算與 C 擴充（curl、zip、utf8），需要寫替代層；記憶體與速度要實測 |
| B. 參考流亡鑑價作者的 pob-zh-engine | 已處理繁中化 | 要確認授權和可攜性 |
| C. 雲端跑 PoB | 實作最簡單 | 需要伺服器，不符合離線優先的原則 |

建議先在 GitHub Actions（桌面 JVM + LuaJ）跑通 HeadlessWrapper，能算出和 PoB 一致的 DPS 再搬到手機。這一步就能判斷 A 方案行不行，不用先投入手機介面開發。

## 第三階段：手機介面
- 比較模式：換一件裝備（例如剛查價的那件），看 DPS、生命、抗性的變化。
- 全域 AI 搜尋與資料庫整合，留到之後。

## 需要你提供
- 2～3 個常用的 PoB 分享碼或連結，自己的和想參考的流派各一，用來測試解碼和計算結果。

## 2026-11-25 更新：角色資料與即時傷害（v1.20.0）

### poe.ninja 角色頁（伺服器用 PoB 算好的 DPS／防禦）
- 公開程式碼裡（多個開源工具，2026-10 前後）用的角色資料網址是
  `GET https://poe.ninja/poe1/api/builds/{version}/character?account=…&name=…&overview={聯盟網址名}&type=exp`，
  回 JSON（`pathOfBuildingExport`、`items`、`jewels`、`flasks`、`skills`、`keyStones` 等）；`{version}` 原本取自
  `https://poe.ninja/poe1/api/data/index-state` 的 `snapshotVersions[]`。
- 2026-11-25 用 curl 實測：`index-state` 回 200，但只剩 `economyLeagues / oldEconomyLeagues / buildLeagues / oldBuildLeagues`，
  **已經沒有 `snapshotVersions`**；`data/build-index-state` 也只有各聯盟統計，沒有版本號；用 0、1、latest 當版本號都是 404。
  角色網頁本身（/zh-tw/poe1/builds/…/character/…）對雲端主機回 Cloudflare 驗證頁（403），無法讀它的 JS 找新網址；
  不嘗試繞過 Cloudflare。
- 結論：目前**沒有可用 curl 驗證的端點**，不實作；之後若能從手機上實際瀏覽時的網路請求（例如使用者自己的瀏覽器開發者工具）
  得到新的版本號來源，再接上。只限 poe.ninja 有收錄的公開角色。

### 已實作（v1.20.0）：PoB 分享碼
- 搜尋框貼上分享碼（或桌寵選單「角色」）：base64url → zlib → XML，離線讀出職業／昇華、等級、主技能、技能連結（寶石等級／品質，
  名稱用查價核心資料翻成台服名）、身上裝備（交換武器與空格略過；點一下展開詞綴）。
- 傳奇裝備每件可「查價」（組成台服 Ctrl+C 文字進查價畫面），「整套傳奇估價」用 poe.ninja（ninjaMany）加總。稀有裝不估。

### 即時傷害計算：可行性評估
1. **在手機上跑 PoB 本體（Lua）**：PoB 是 Lua 5.1＋LuaJIT 專用模組，計算核心（Modules/Calc*.lua、Data/*）約數十 MB 資料，
   需要 Lua 直譯器（Android 可用 LuaJ〔MIT，純 Java，但沒有 LuaJIT 的 bit／ffi 擴充，需要補〕或 NDK 編 LuaJIT）、
   PoB 的 HeadlessWrapper（官方有給無介面執行用）、與 PoB 資料同步。授權：PoB 是 MIT，可以內嵌但要附授權。
   工作量大（估計數週），APK 會增加 20–40 MB；每次改版要更新資料。可行但不建議先做。
2. **自己重寫計算**：PoB 的計算規則極多（數千條詞綴的特殊處理），重寫不實際。
3. **用伺服器算好的結果**：poe.ninja 角色頁就是這個做法（見上，目前端點找不到）；pobb.in 等分享站只存分享碼不算 DPS。
- 建議：維持 1（之後有需要再評估 LuaJ＋HeadlessWrapper 的原型），短期以「分享碼看技能裝備＋傳奇估價」為主。
