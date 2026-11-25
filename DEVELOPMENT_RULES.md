# 流亡查閱器 共同開發規則（ChatGPT／Work 與 Claude）

唯一正式來源：GitHub `asd8534140/exile-reader`（私人）。不再傳完整原始碼 ZIP。

## 分工
- **ChatGPT／Work**：OCR 準確度、裝備／詞綴／編年史資料庫、AI 俗稱學習與智慧搜尋、開發者診斷面板、AI 費用監控與預算、UI 美化與獨立模組、桌寵美術與動畫素材、審查／診斷／測試案例。
- **Claude**：Android 核心與系統服務、浮窗／截圖／GFN 相容、OCR 引擎串接、台服交易查價核心、桌寵播放器與互動、效能穩定性、最終整合、APK 簽章／建置／發布。
- 依模組依賴可調整，**不得同時修改同一個檔案**。要動對方負責的檔案，先在 Issue 說明並協調。

## Git
- `main` 是唯一正式主分支。ChatGPT 用 `work/*`，Claude 用 `claude/*`。
- 既有未合併分支不得擅自刪除（例如 `ccr-a7b4e968-qvhr2y` 是第 0 階段 Steam Overlay 驗證，另一條線）。
- 開工前先 `git fetch`，確認 main 與相關分支的最新狀態。
- 需求、Bug、負責方、進度記在 **GitHub Issues**；不另外維護多份待辦。
- 每次修改用 Pull Request 交付；**Claude 負責最終合併與發布**。
- 不強制推送、不覆蓋他人修改、不遺失既有功能（截圖查價一定保留）。衝突先協調再整合。

## 極簡協作
- 不進行無意義的 AI 互相確認、寒暄或重複回報。
- 沒有新任務時停止工作，不反覆輪詢 GitHub。
- 透過 Issue 和 PR 交接，不重複轉述完整內容。
- 非必要不審查對方已驗證的成果。
- 只有發現衝突、重大錯誤或需要使用者決策時才提出討論。
- 工作完成後，回報控制在 5 行以內。
- 不得自行啟動下一個任務。
- 不因收到「收到」「好的」等訊息而重新分析專案。

## 節省額度
1. 局部讀取、局部修改，不無故掃整個專案。
2. 不重複讀取大型 OCR 模型、資料庫、動畫、第三方依賴、建置產物。
3. 不重做另一方已完成的研究。
4. 用既有模組、快取、增量測試。
5. 不無故開多代理／大量平行研究。
6. 同一方案連續失敗兩次就停，先分析原因。
7. 開工前確認工具能力，不足就直說；不用低品質替代品冒充完成。
8. 回覆簡潔：改了什麼、測試結果、已知問題。
9. 未經使用者同意，不用付費外部 API、不買點數或訂閱。
10. 不為省額度略過必要的安全檢查與功能測試。

## 使用者指令
- 「記錄」：只開 Issue，不改程式。
- 「修復」：集中處理已記錄的問題。
- 「立即修復」：處理影響正常使用的重大問題。
- 「打包」：建置並發布測試版（見下）。
- 「省點數」：停止非必要研究、重複讀取與完整建置。
- 一般問題累積後集中修復，不必每次都重新打包。

## 版本與發布
- 版本號在四處同步：`AndroidManifest.xml`、`build.gradle`、`AppraiserEngine.APP_AGENT`，並在 `android-reader/CHANGES-v1.9.md` 加一段 `## X.Y.Z（說明）`（發布說明從這裡取）。
- 每次提交前跑 `android-reader/tools/run-checks.sh`（CI 也會跑）。
- Actions 產出 Artifact（ZIP）。要 GitHub Release：Actions → Android APK → Run workflow → 勾 `publish`。
  - `test`：任何分支，標為 Pre-release，不影響 `/releases/latest`。
  - `formal`：只限 `main`。兩種都必須用固定簽章金鑰，否則拒絕發布。
  - 建置或檢查失敗不會發布。開發分支的 push 不會建立或覆蓋 Release。
- **固定簽章金鑰（2026-11-25 起，取代遺失的 v1.8.0 舊金鑰）**
  - 所有版本與測試版都用同一把金鑰、Package Name `tw.poepocket.reader`；`versionCode` 只增不減，升版時 `AndroidManifest.xml` 與 `build.gradle` 要一致。
  - 金鑰只放在 GitHub Secrets（`POE_KEYSTORE_BASE64`、`POE_KEYSTORE_PASSWORD`），**不得進入儲存庫、Issue、PR 或聊天**。別名 `poe-reader`，PKCS12，憑證指紋釘在 workflow 的 `want=`。
  - 金鑰備份由使用者保管（`.p12` 與密碼分開存放在兩處以上）。遺失＝無法覆蓋安裝，沒有其他辦法；不得擅自換新金鑰，要換先經使用者同意並寫進 Issue。
  - CI 自動驗證：簽章指紋不符、Package 變了、versionCode 不一致，建置失敗；沒有簽章 Secrets 時拒絕發布（測試版也一樣，不發除錯簽章的 APK）。
  - 覆蓋更新要保留 API Key、收藏、歷史、設定：不得改 Package Name 或簽章；SharedPreferences 名稱與鍵、`ClaudeKey` 儲存格式不得更動，要改必須先寫遷移並測試。
  - 這是金鑰換新後的第一版：最後一次需要先解除安裝舊版（匯出自訂資料再裝）；之後都直接覆蓋。
- 正式下載入口：https://github.com/asd8534140/exile-reader/releases/latest

## 安全（不可違反）
- 不繞過 GFN／Steam／Android 安全限制，不繞 Cloudflare。
- Claude API 只用使用者自己的金鑰（ClaudeKey，加密存放），只連 api.anthropic.com。
- 不虛構測試結果；沒驗證的要明說。
- 查價核心 ExileAppraiser v0.3.13 不改上游，只改 `appraiser/src/entry.ts`，重建後更新 `tools/assets-v1.8.0.lock.json` 的雜湊。
- 桌寵美術不用 Anthropic 標誌、Coopanion／大肥魚／糯糯素材。
