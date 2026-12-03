# 模組架構與檔案位置

App：純 Java Android（`android-reader/`，package `tw.poepocket.reader`），無 Kotlin。原始碼 `android-reader/src/tw/poepocket/reader/`。

| 功能 | 主要檔案 |
|---|---|
| 浮窗、桌寵、截圖流程 | `OverlayService.java`、`ReaderView.java`（大，畫面全在這）、`ScreenshotService.java`、`CaptureSession.java`、`SnapshotOverlay.java`、`RegionOverlay.java` |
| 桌寵 | `PetView.java`（Canvas）、`PetBubble.java`、`PetMath.java`（純規則）、`PetSettings*.java`；設計 `android-reader/PET-DESIGN.md` |
| 本機 OCR | `FrameOcr.java`、`PaddleOcr.java`、`PaddleEvidence.java`、`assets/ocr/`、`assets/ppocr/` |
| AI 截圖查價 | `ClaudeVision.java`（含寶石／名稱校正）、`ClaudeKey.java`、`ItemText.java`、`ItemEvidence.java` |
| 查價核心 | `AppraiserEngine.java`（WebView 呼叫 `assets/appraiser/exile-core.js`）；原始碼 `appraiser/src/entry.ts`（只改這個）；上游 ExileAppraiser v0.3.13 不改 |
| 幫我買（買裝） | 讀句子：`GeminiSearch.java`（句子＋記憶→Gemini→官方名稱→Plan）、`OfficialTerms.java`（台服官方字庫表＝`assets/appraiser/data/poe1/cmn-Hant/{items,stats}.ndjson`）、`SearchMemory.java`（更正後的永久記憶，SQLite）、`GeminiKey.java`（鑰匙）；畫面：`ReaderView.finder／showGeminiPlan／correctGemini`；交易條件與查詢：`TradeFinder.java`（`parse` 只剩 PoB／截圖查價使用） |
| 編年史（PoEDB） | `Poedb.java`（解析、表格輔助）、`AffixCatalog.java`、`CardArt.java`、`DivinationDrops.java`、`ClusterEnchants.java`；顯示在 `ReaderView` |
| 倉庫估價 | `StashAppraiser.java`、`OverlayService.stashQuick` |
| 聊天 | `ChatSession.java`（首頁已隱藏，等桌寵點擊） |
| PoB | `PobCode.java`（分享碼）、`PobSources.java`（各網站）、`PobLibrary.java`、`PassiveTable.java`、`PobLua.java` + `PobCalcService.java`（LuaJ，`:pob` 獨立程序）；計畫 `android-reader/POB-PLAN.md` |
| 資產讀取 | `AssetStreams.java`（Gradle 會把 `.gz` 資產解壓並去掉副檔名，兩種都要能讀） |
| 資料庫 | `assets/itemdb/*`、`assets/appraiser/data/` |
| 測試 | `android-reader/tests/`（JVM 檢查）、`android-reader/tools/run-checks.sh` |
| 建置 | `.github/workflows/android-apk.yml`、`android-reader/build.gradle`、`tools/pack_pob.sh`（PoB 套件，CI 產生不進 git） |
| 其他計畫 | `android-reader/FILTER-PLAN.md`（物品過濾，暫停） |
| 第 0 階段 Steam Overlay 驗證 | 另一條分支 `ccr-a7b4e968-qvhr2y` 的 `probe/`（未合併，另一條線） |

- `android-reader/exam/`、`android-reader/tests/ExamRunner.java`、`ExamRegressionCheck.java`：智慧搜尋考試環境（見 [EXAM_PROCESS.md](EXAM_PROCESS.md)）。
