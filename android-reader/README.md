# 流亡查閱器 v1.7.9｜Codex 精簡交接

這份 ZIP 以 v1.7.9 完整發行原始碼為基礎。Java App、WebView 自有 JavaScript、選用 AI 閘道、Android Manifest、UI 資源、測試及資料生成器均可直接閱讀。原 App 未使用 Kotlin、TypeScript 或 Gradle；此包另外提供 Gradle 建置入口，原有 shell 打包腳本也一併保留。

## 先從這些檔案接手

| 功能 | 入口 |
|---|---|
| 主畫面、浮窗、框選與截圖 | `MainActivity.java`、`ReaderView.java`、`OverlayService.java`、`SnapshotOverlay.java`、`ScreenshotService.java`、`CaptureSession.java` |
| 免費本機 OCR 與備援 | `FrameOcr.java`、`PaddleOcr.java`、`PaddleEvidence.java`、`assets/ocr/read-screenshot.js` |
| 物品庫與詞綴驗證 | `ItemEvidence.java`、`EquipmentHints.java`、`assets/itemdb/SOURCES.txt` |
| 區間編輯、查價相關既有程式碼 | `AffixFilter.java`、`ReaderView.java`、截圖查價 `ScreenshotVision.java`／`ScreenshotPrice.java`／`ScreenshotMods.java` |
| AI 選用備援 | `VisionReadout.java`、`AiLookup.java`、`ai-gateway/README.md` |
| B 階段已測成果與限制 | `README-v1.7.9.md`、`tests/BFinalReplay.java` |

v1.7.9 已完成 B 階段裝備辨識與篩選編輯。C／D 階段的流亡鑑價核心整合與掛單查詢仍待開發。優先沿用原始畫面裁切、本機離線 OCR 與可驗證的數值。GFN 實機操作與耗時仍需驗證。

## 還原資源

只接手閱讀或修改程式碼時，直接上傳此精簡 ZIP。要建置 APK 時，在可下載資源的環境取得[原始 v1.7.9 完整發行 ZIP](https://chatgpt.com/library?file_id=libfile_c2e8f68f6c808191a38e5b6741f9dc6d&account_id=personal)。完整包可留在本機，無須上傳至 Codex。從精簡版解壓後的 `android-reader/` 執行：

```sh
python3 tools/restore-assets.py /path/to/POE-Reader-Source-v1.7.9.zip
python3 tools/restore-assets.py --check
```

腳本只取用清單中的 14 個資源，先檢查原 ZIP 中所有目標的 SHA-256，再寫入缺少或不符的資源。每個檔案的確切放置路徑與 SHA-256 見 `tools/assets-v1.7.9.lock.json`，來源及授權見各目錄的 `SOURCES.txt`。

| 資源與放置路徑 | 版本及原始來源 |
|---|---|
| `assets/ppocr/ch_PP-OCRv4_{det,rec}_infer.onnx` | [rapidocr-onnxruntime 1.4.4 的 wheel](https://pypi.org/project/rapidocr-onnxruntime/1.4.4/#files)，取其中相同檔名的 ONNX |
| `assets/ppocr/PP-OCRv6_rec_small.onnx` | [RapidAI v3.9.2 ONNX](https://www.modelscope.cn/models/RapidAI/RapidOCR/resolve/v3.9.2/onnx/PP-OCRv6/rec/PP-OCRv6_rec_small.onnx) |
| `assets/ocr/` 的 Tesseract 發行 JS、WASM、語言權重及傳奇索引 | 完整 ZIP 提供本版確切快照。上游 Tesseract.js／Core、tessdata_fast 4.1.0（繁中）、Debian 英文語言包和 PoEDB 的來源記錄見 `assets/ocr/SOURCES.txt`。原發行記錄未標出所有上游套件的精確版本，以鎖定 SHA-256 為準 |
| `assets/itemdb/` 的雙語詞庫及衍生索引 | [ExileAppraiser v0.3.13](https://github.com/Hsiung-Shao/exile-appraiser/tree/v0.3.13/data/poe1) 及 [Path of Building 釘選提交](https://github.com/PathOfBuildingCommunity/PathOfBuilding/tree/0d3691db2f99f415a249d2ea3dc362d8af2b68db/src/Data)。完整 ZIP 提供轉換後的 v1.7.9 快照，省去原資料轉換。傳奇索引生成器與手動覆寫隨精簡包保留 |

## 建置

安裝 JDK 17、Python 3、Gradle 8.9 及 Android SDK Platform 35。設定 Android SDK 路徑後執行 `gradle assembleDebug`。Gradle 設定釘選 AGP 8.7.3（Google Maven）、ONNX Runtime Android 1.20.0 與 jsoup 1.19.1（Maven Central）。Android Studio 可直接開啟 `android-reader/`。Gradle 發行包可從 [Gradle 8.9](https://services.gradle.org/distributions/gradle-8.9-bin.zip) 取得。未附 wrapper 二進位或 SDK。

新入口的 debug 簽章與原發行版可能不同，測試請用獨立裝置或模擬器。要覆蓋既有 App 並保留資料，須使用原發行簽章。原有 `build-apk.sh` 支援這個流程，從上層目錄執行，並依腳本指定本機工具及金鑰。簽章金鑰、密碼與 API 金鑰均未隨包提供。
