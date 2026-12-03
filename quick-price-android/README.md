# 流亡查價（簡潔版）

浮動視窗查價 App：打一句口語 → Google Gemini 翻成台服官方名稱 → 對照本地「台服官方字庫表」取得代碼 → 開啟官方交易市集（或直接看直購價）。

## 怎麼用

1. 安裝後打開 App，按「允許顯示在其他 App 上層」。
2. 到 [Google AI Studio](https://aistudio.google.com/apikey) 免費申請 Gemini API 鑰匙，貼到設定頁，按「儲存設定」。
3. 按「開啟浮動視窗」，畫面上會出現藍色圓鈕「查」；點一下展開。
4. 輸入例如「瓦免腐血的風暴壟罩」→ 按「查詢」。
5. 下方會列出辨識出的裝備與詞綴。不對就按橘色「更正」，從字庫表搜尋並點選正確的名稱。
   點選後會自動記住「原本寫法 ＝ 官方名稱」，下次就會優先套用。
6. 按「查直購價」看最便宜的 10 筆，或按「開啟市集」直接開官方市集網頁。

已記住的規則可以在設定頁最下面查看或刪除。

## 程式檔案（全部在 `src/tw/poepocket/quickprice/`）

| 檔案 | 做什麼 |
|---|---|
| `MainActivity.java` | 設定頁：Gemini 鑰匙、台服／國際服、賽季、已記住的規則 |
| `OverlayService.java` | 浮動圓鈕與面板的開關 |
| `QueryPanel.java` | 浮動面板畫面：輸入、結果、更正、市集按鈕 |
| `Gemini.java` | 把句子＋記憶規則送給 Gemini（每次獨立，不帶對話歷史） |
| `Plan.java` | 一次查詢的條件：讀 Gemini 回覆 → 套記憶 → 對照字庫 → 組市集查詢 |
| `Dictionary.java` | 台服官方字庫表（`assets/dict/`） |
| `MemoryStore.java`、`Rule.java` | 永久記憶（手機本地 SQLite） |
| `Trade.java` | 官方交易市集：賽季、查詢、直購價 |
| `Settings.java`、`Ui.java` | 設定讀取、共用畫面樣式 |

字庫表由 `tools/build_dictionary.py` 從 ExileAppraiser v0.3.13 的繁中資料產生（來源見 `assets/dict/SOURCES.txt`）。
核心檢查：`tests/PlanCheck.java`，GitHub Actions 打包前會自動跑。
