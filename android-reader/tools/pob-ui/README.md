# PoB 原版 UI 跑在 LuaJ 上（Java SimpleGraphic）

結論：**可行**。PoB 自己的 Launch.lua / Main.lua / Build 全部分頁在 LuaJ 上原樣執行（只有既有的 PobLua 載入時語法改寫），
繪圖由 Java 版 SimpleGraphic（`PobSg*.java`）記錄成繪圖指令，再由宿主光柵化（桌面用 Java2D，App 用 Canvas/GL）。

## 檔案
- `src/.../PobSg.java`：SimpleGraphic（約 40 個函式）；錄製 draw ops，圖片/字型/檔案/輸入。
- `src/.../PobSgFont.java`、`PobSgTga.java`：PoB 自帶點陣字型（.tgf 度量 + .tga 圖集）。Android 不能解 TGA，所以自備解碼器。
- `tests/PobSgRun.java`：桌面 JVM 測試台，載入 `h/real.xml`，跑選單→載入 build→9 個分頁→點擊 Items→輸出 PNG。
- `tools/pob-ui/webp2png.py`：桌面測試台用，把 .webp 轉 .webp.png（Android 的 BitmapFactory 原生支援 WebP，不需要）。

## 執行
`javac -cp luaj.jar -d out src/.../PobSg*.java src/.../PobLua.java tests/PobSgRun.java`
`java -Xmx1g -cp luaj.jar:out tw.poepocket.reader.PobSgRun <PoB 根目錄> <輸出資料夾> <build.xml> [w h]`

## 實測（桌面 JVM，1280x720，非手機）
- 啟動：Launch 128 ms；資料載入（Main.Init）約 6.2 s；選單首幀約 3 s。
- 單幀 Lua 時間：樹 84–175 ms（約 9,000 個繪圖呼叫）、Skills 85–135、Items 36–65、Calcs 31、Config 80–125、其餘分頁約 25–30 ms。
- 堆積記憶體：載入 build 後約 500–600 MB（JVM 上限設 1 GB）。
- Java 端 SimpleGraphic 本身很便宜：9.8 萬次 DrawImage 共 31 ms；最貴是 DrawStringWidth（1.6 萬次 152 ms）。瓶頸是 LuaJ 執行 PoB 的 Lua。
- 計算一致性：UI 路徑跑出的 `mainOutput` 與真 LuaJIT（tools/pob-reference）比對 753 欄位 **0 差異**。

## 發現並修正的 LuaJ 差異
- `string.format("%.2f", x)` 在 LuaJ 忽略精度（印成 2.0533333333）。PobSg 以 C printf 相容版覆蓋 `string.format`；只影響顯示字串，不影響計算。

## 阻礙 / 待辦
1. `lcurl.safe`（交易、更新、OAuth 的 HTTP）：目前回 nil；需 HttpURLConnection 版 shim。
2. `LaunchSubScript`（更新/交易/OAuth 用子執行緒）：目前為空實作；需子 Globals + 執行緒。
3. 圖片：PNG/WebP 由宿主 Decoder 提供（Android 用 BitmapFactory）；TGA 由 PobSgTga。缺 8 張（部分來源本來就沒有 png；bloodline/ascendancy-3.webp 測試台未轉檔），PoB 容忍缺圖。DDS 未驗證。
4. `lua-utf8`：目前以 string 函式代替（ASCII 正確；中文/多位元組字串需真正的 UTF-8 實作）。
5. `re2`、`socket` 未用到的路徑尚未驗證。
6. 資源：PoB src+runtime 約 23 MB 需隨 App 打包或首次下載。
7. 測試台畫面小瑕疵：開發模式警告文字重疊（PoB 本身在 devMode 的顯示，非 SimpleGraphic 問題）。

## 手機可行性（誠實估計，未在手機上測量）
這裡沒有手機，以下純屬推估：桌面 JVM 上樹畫面單幀約 0.1–0.17 s；LuaJ 在 ARM 手機上通常比桌面慢 2–4 倍，
故樹畫面約 0.3–0.6 s／幀（約 2–3 FPS），靜態分頁（Calcs/Notes）約 0.1 s。平移縮放樹會卡，需降低重繪頻率或快取；
一般點擊操作與檢視可用。初次載入資料在手機約需 15–30 s。記憶體 500–600 MB 對部分手機偏高，需實機驗證。
