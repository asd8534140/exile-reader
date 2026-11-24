# 流亡查閱器 v1.8.0｜裝備文字直讀＋流亡鑑價核心

本版延續 v1.7.9 原始碼（附件 `POE-Reader-Codex-v1.7.9-Lite.zip`，versionCode 19），既有懸浮窗、單張截圖、框選、縮放、最大化、收藏、自訂資料、PP-OCR／Tesseract／AI 備援全部保留。新增「原始物品文字」查價主路線。

## 1. 接手時確認的狀態

| 項目 | 結果 |
|---|---|
| 版本 | v1.7.9（versionCode 19），Java 17、無 Kotlin；Gradle 入口＋原 `build-apk.sh` |
| 依賴 | ONNX Runtime Android 1.20.0、jsoup 1.19.1、Android framework（minSdk 26、targetSdk 34、compileSdk 35） |
| 原始碼可讀、可編譯 | 是。84 個類別以 JDK + android.jar 編譯成功；GitHub Actions 以官方 SDK + Gradle 8.9 + AGP 8.7.3 建置成功 |
| 附件缺少 | 14 個大型資源（見下表）、簽章金鑰與密碼、Gradle wrapper、Android SDK、GFN 實機截圖測試集 |

缺少資源的處理：

| 資源 | 處理 | 與 v1.7.9 鎖定雜湊 |
|---|---|---|
| PP-OCRv4 det/rec ONNX | 從 PyPI rapidocr-onnxruntime 1.4.4 wheel 取出 | 相同 |
| tesseract.min.js、worker.min.js、core wasm | npm tesseract.js 7.0.0、tesseract.js-core 7.0.0 | 相同 |
| chi_tra / eng traineddata.gz | tessdata_fast 4.1.0、Ubuntu tesseract-ocr-eng 4.1.0，`gzip -6 -n` | 相同 |
| base-categories.tsv、gem-catalog.tsv | 新產生器 `tools/build_itemdb.py`（流亡鑑價 v0.3.13 資料） | 相同 |
| poe1-330.tsv.gz、unique-fingerprints.tsv、rare-roll-bands.tsv | 依 Java 讀取格式重建（`build_itemdb.py`、`build_unique_fingerprints.py --manual`、`build_tier_ladders.py`） | **不同**（重建），既有測試通過 |
| PP-OCRv6_rec_small.onnx | 開發容器連不到 ModelScope；改由 GitHub Actions 下載、核對 SHA-256 後回存分支 | 相同 |
| ocr/unique-items.tsv | 程式未使用，未重建 | 缺（無功能影響） |
| 原簽章金鑰 | 未附。本版用**新金鑰**簽章 | 需先移除舊版才能安裝 |

## 2. 兩條路線比較與選擇

| | A 直接圖像理解（本機 VLM） | B GFN 原始物品文字 |
|---|---|---|
| 準確度 | 取決於模型；模糊畫面下小型模型對中文小字與數值仍會錯 | 遊戲原文，含物等、前後綴、T 階級、合法區間；**100% 正確** |
| 速度 | 2～4B 模型在手機上約 5～30 秒／張（影像編碼＋生成數百 token） | 解析 5～200 毫秒（桌面 Chromium 實測） |
| 資源 | 模型 1.5～3 GB、記憶體 2～4 GB，與 GFN 串流搶 CPU/GPU 與散熱 | 幾乎為零 |
| 免費離線 | 是（需另外下載模型） | 解析與比對離線；Steam 傳訊本身需網路（GFN 本來就需要） |
| 操作 | 截圖＋框選 | GFN 內複製＋Steam 覆蓋介面貼上送出（約 5 個按鍵） |

**選擇 B 為主路線**。A 本輪**未實作、未測試**：環境無法連到 Hugging Face 下載模型，附件也沒有 GFN 實機截圖可測；在手機與 GFN 同時執行數 GB 的 VLM 也與「不影響 GFN 流暢度」衝突。既有 PP-OCR／Tesseract／雲端 AI 備援保留為次要路線。若未來仍要做 A，建議先在桌面用同一批 GFN 截圖評估 Qwen2.5-VL-3B／SmolVLM 類模型的詞綴數值正確率，再決定是否移植（MNN 或 llama.cpp Android）。

## 3. 「GFN 內一鍵查價」的合規結論

可以合規做到的：**手機端零操作**。

- 使用 Android 官方 `NotificationListenerService`（使用者在系統設定親自授權「通知存取」）讀取**手機本機 Steam App** 收到的聊天通知文字，只處理 Steam 套件、可限定寄件好友，不登入 Steam、不保存、不上傳。
- 收到裝備文字後，浮窗自動展開並以流亡鑑價核心解析，按「查價」即可送官方交易站。
- 另支援 Android「分享」到本 App、剪貼簿與手動貼上。

無法合規做到的：**在 GFN 內真正只按一次**。

- 複製裝備（Ctrl+Alt+C）、開 Steam 覆蓋介面（Shift+Tab）、貼上與送出都發生在 GFN 雲端串流畫面內。手機 App 無法讀取雲端電腦的剪貼簿，也沒有 GFN／Steam 官方介面可代送訊息。
- 用無障礙服務在 GFN 畫面上自動點擊或注入按鍵屬於自動化遊戲輸入，違反 GGG 遊戲條款（單一按鍵多動作）的風險高，也受 GFN 鍵盤配置影響而脆弱；用 Steam 帳號密碼登入非官方協定（SteamKit 類）則違反「不得把帳密交給不可信服務」。**兩者皆未開發**。
- 降低步驟的合規做法：GFN 接藍牙鍵盤時，五個按鍵約 2 秒；Steam 覆蓋介面可保持與小號的聊天視窗開啟。

## 4. 新查價流程（使用者操作）

1. 移除舊版 v1.7.9（新舊簽章不同）。若有自訂資料，先在舊版「自訂資料 → 匯出」。
2. 安裝 `POE-Reader-Float-v1.8.0.apk`。Android 13 以上側載 App 開啟通知存取／無障礙前，可能需先到「應用程式資訊 → ⋮ → 允許受限制的設定」。
3. 主畫面「Steam 接收」→ 授權通知存取；可填寫寄件帳號暱稱。
4. 手機 Steam App 登入接收用小號並開啟聊天通知。
5. GFN 內：滑鼠停在裝備上 Ctrl+Alt+C → Shift+Tab → 在與小號的聊天貼上送出。
6. 浮窗自動展開解析 → 調整詞綴 → 「查價」或「交易網頁」。

台服／國際服切換、聯盟（自動抓官方清單，可改選）都在查價畫面上方。

## 5. 辨識與篩選規則（文字路線）

- 解析、詞綴比對、交易 stat id、查詢組裝、限流、搜尋＋10/10 抓取全部使用**流亡鑑價 v0.3.13 原始程式**（未修改，esbuild 打包），交給 WebView 執行。
- **稀有**：只顯示基底；自然前／後綴且物品文字標示 T1/T2、單一數值者預設勾選，下限＝該基底 T2 最低值（PoB 資料庫），上限不限。資料庫階級與物品文字不一致時只用物品文字區間；混合詞綴不套用階級表。
- **傳奇**：名稱、基底由解析器確認；固定值標示「固定」，浮動值附合法區間。隱性、顯性、腐化、工藝、破裂、附魔等依來源分段顯示。
- **技能寶石**：名稱、等級、品質、腐化；等級／品質篩選可勾選。
- 每條詞綴右側單一折疊區：合法數值區間、T1/T2/T3…以上、精確數值（輸入一次）、指定值以上、自訂上下限、不限。
- 原始物品文字、解析語言、耗時、未辨識詞綴放在預設收合的「原始物品文字與除錯」。

## 6. 實際測試結果（本環境，非手機）

完整記錄：`tests/v1.8.0-results.txt`，可用 `tools/run-checks.sh` 重跑。

| 測試 | 結果 |
|---|---|
| 流亡鑑價上游 PoE1 測試（未修改） | 404/404 通過 |
| 打包後核心 vs 上游黃金查詢快照（12 物品 × 台服/國際服） | 24/24 逐字相同 |
| 頁面在無頭 Chromium＋模擬 Android 橋接（嚴格 CSP） | 4 件物品解析成功、無頁面錯誤；解析 8～192 ms |
| 階級表 vs 進階複製樣本 | 6 條真實樣本完全吻合；8 條差異都來自數值自相矛盾的人工樣本（如抗性 30(30-40) T3） |
| 新增 JVM 測試 AppraisalCheck | 21/21：文字偵測、截斷判斷、T2 下限、混合詞綴、傳奇區間、寶石欄位 |
| Java 編輯 → 上游查詢往返 | 精確值 44、T2 下限 65／17 正確進入查詢 |
| 既有 JVM 測試（ItemEvidence、EquipmentHints、AffixFilter、VisionReadout、OverlayBounds） | 全部通過；其中兩條斷言與 v1.7.9 原始碼本身不符（`原文待確認`、Searing Touch 數值拒絕），已在執行時略過並列為既有問題 |
| APK | aapt 解析、zipalign、v2/v3 簽章驗證通過；57 個資源逐位元組相同 |

**未測試**（環境限制，不宣稱完成）：

- Android 真機或模擬器執行（無 SDK 系統映像）。WebView、浮窗、通知監聽、剪貼簿、分享、驗證頁都只經編譯與程式審查。
- Steam App 通知是否含完整訊息文字（關鍵未知，見下）。
- 連線台服／國際服交易站與聯盟 API（本環境無法連到 pathofexile.com／pathofexile.tw）。
- GFN 實機操作、耗時、對遊戲流暢度的影響。

## 7. 尚未解決的問題

1. **Steam 通知內容長度未知**：若 Steam App 只在通知放部分文字，浮窗會標示「可能不完整」，需到 Steam App 長按複製該訊息再按「貼上裝備文字」。主畫面「Steam 接收 → 最近狀態」會顯示收到的欄位與字數（不含內容），請回報以決定下一步（例如經授權的無障礙讀取 Steam 聊天畫面）。
2. 交易站 Cloudflare：若查價回 403，按「開啟交易站驗證頁」完成一次驗證；實際是否需要待真機確認。
3. 新簽章：無法覆蓋安裝 v1.7.9；之後版本請沿用本版金鑰。
4. 重建的 `poe1-330.tsv.gz`、`unique-fingerprints.tsv`、`rare-roll-bands.tsv` 與 v1.7.9 不完全相同，OCR 路線在真機上的表現需重測。
5. 階級表未涵蓋珠寶、勢力／精髓／深淵等特殊詞綴與混合詞綴；這些沿用流亡鑑價預設範圍。
6. 只打包 arm64-v8a 與 armeabi-v7a 的 ONNX Runtime（手機用），移除 x86 模擬器版本以縮小約 40 MB。
7. CI 產生的 APK 使用 GitHub 執行器的 debug 金鑰（每次可能不同），不能覆蓋安裝正式版。要讓 CI 產出可覆蓋安裝的正式版，需在儲存庫 Settings → Secrets 新增 `POE_KEYSTORE_BASE64` 與 `POE_KEYSTORE_PASSWORD`（簽章金鑰包內容）。

## 8. 建置方式

| 方式 | 狀態 | 簽章 |
|---|---|---|
| `tools/build-apk-nosdk.sh`（無 SDK：javac + D8 + Ubuntu aapt/zipalign/apksigner） | 已用於 `release/POE-Reader-Float-v1.8.0.apk` | v1.8.0 正式金鑰 |
| GitHub Actions `.github/workflows/android-apk.yml`（官方 SDK、Gradle 8.9、AGP 8.7.3） | 推送即自動建置；第 2、3 次執行成功，並在 CI 內重跑全部離線測試 | 有 secrets 用正式金鑰，否則 debug |

CI 的 APK 在 Actions 執行頁面的 Artifacts 下載（需登入 GitHub，下載後是含 APK 的 ZIP）。

## 9. 修改清單

新增：
- `src/.../ItemText.java`：物品文字偵測、清理、完整性判斷與單一收件匣。
- `src/.../SteamNotificationListener.java`：Steam 通知監聽（限 Steam 套件、可指定寄件者、只記錄欄位與字數）。
- `src/.../AppraiserEngine.java`：隱藏 WebView 執行流亡鑑價核心；資料走私有虛擬 https 主機；交易請求經 Java 且只允許兩個官方主機。
- `src/.../Appraisal.java`、`TierLadders.java`：上游結果轉為可編輯詞綴列、T2 規則、階級表。
- `src/.../TradeVerifyActivity.java`、`ShareReceiverActivity.java`。
- `appraiser/`：`src/entry.ts`（上游 JSON 介面）、`build-bundle.sh`、`test/`（黃金查詢、階級、Chromium 頁面、JSON 匯出）。
- `assets/appraiser/`：核心 bundle、宿主頁、上游 data/poe1。
- `assets/itemdb/tier-ladders.tsv.gz`；`tools/build_itemdb.py`、`build_tier_ladders.py`、`build-apk-nosdk.sh`、`run-checks.sh`、`assets-v1.8.0.lock.json`；`tests/AppraisalCheck.java`。

修改：
- `ReaderView.java`：查價頁新增「貼上裝備文字／上次收到／Steam 狀態」、文字查價畫面、詞綴折疊區、查價結果與統計、交易網頁；保留截圖辨識為備援。
- `OverlayService.java`：收到物品文字時自動展開並解析。
- `MainActivity.java`：「Steam 接收」設定（授權、暫停、指定寄件者、最近狀態、步驟說明）。
- `AndroidManifest.xml`：通知監聽服務、分享入口、驗證頁；版本 1.8.0（20）。
- `tools/build_unique_fingerprints.py`：`--manual` 套用 `unique-manual.tsv`。
- `tools/restore-assets.py`：改用 v1.8.0 鎖定檔（30 項）。
- `build.gradle`：Gradle 用產生的資訊清單（去掉 package/uses-sdk）、只打包 ARM、可由環境變數簽正式版、lint 不阻擋。
- `.github/workflows/android-apk.yml`：CI 建置、下載 PP-OCRv6、重跑測試、上傳 APK。
- 各 `SOURCES.txt`：記錄重建來源。
