# AIROOM 交接與離線審查

本目錄保存 v1.5.2 正式版與 v1.5.3 離線修正版。快照保留原始碼、授權、測試、人工驗收可確認的資訊，以及可離線重播的紀錄。兩版的遊戲資料和驗證程式均沿用保存版本。

| 快照 | 來源與狀態 | Worker 入口 SHA-256 |
| --- | --- | --- |
| [v1.5.2](v1.5.2/) | 正式 Cloudflare Worker 版本 `108996c9-97c1-4db1-9a7f-9a147d35fea1`。以 v1.5.1 `3c3fa1c9` 為基礎。 | `e572e1413d1f9abad206823b11b732310a223bcd887a746ff404784ce9d2dc17` |
| [v1.5.3](v1.5.3/) | 從同一個 v1.5.2 正式入口組裝。保存包內的 Worker 與 r8 在本機服務綁定完成驗收。 | `69f59afd4ab7b55e84a528b4fa4fc126b27b4a1a22eab9a705625ea8c3f7019f` |

交接前 GitHub `main` 在 `3340208a313dcd9c4c44ec3eeead7a78d0944e15`。既有 `1f34cfdf464fa4cbf475732d8815a8a93550e121` 的 `android-reader/teach-room/worker/worker.js` 是兩版組裝腳本驗證的舊 Worker 基底。既有 `work/gpt-pure-330-handoff` 的 `12e5c5b028d122557d567f0adef5807c34869598` 有早期語意規劃器。這些原分支不含這兩版整合快照。

## 開始審查

| 審查項目 | 路徑與入口 |
| --- | --- |
| System Prompt、User Prompt、模型切換 | 兩版的 `source/worker/studio-v15.js` 中 `studioStudyPrompt`、`studioInfer`。通用回覆協議見 `source/dist/core.js` 的 `prompt`、`automaticPrompt`。封裝方式與差異見 [模型請求與驗證](audit/MODEL-REQUEST.md)。 |
| AI 請求組裝、用量、停止原因 | `source/worker/build-v15.py` 內的 `callReal` 組裝程式，以及 `source/upstream/worker-1f34c.js`。解包後可直接讀取兩版 `candidate/worker-v1.5.mjs`。 |
| 查詢能力、動作定義與驗證 | `source/dist/core.js`、`plan.js`、`resolver.js`、`research.js`、`poe-named.js`。研究回覆的 [審查用 JSON Schema](audit/research-reply.schema.json) 與 r8 的 [原始 JSON Schema](v1.5.3/r8/engine/semantic-composite/semantic-plan.schema.json)。 |
| 知識候選檢索 | `source/worker/studio-v15.js` 的 `studioRules`，`source/dist/resolver.js`、`research.js`、`research-data.js`、`handoff-knowledge.js`、`verified-knowledge.js`。v1.5.3 另包含 `r8/service.py` 的規則載入及查詢。 |
| 對話、任務與治理 | `source/worker/studio-v15.js` 的 `studioAnswer`、`studioWaitForAnswer`、`studioRoute`，以及 v1.5.3 的 `studioQueueAnswer`、`studioStop`。`source/dist/studio.js` 是前端。D1 結構在兩版 `source/worker/studio-v15.sql`、`candidate/d1-v1.5.sql`。 |
| 完整 r8 | `v1.5.3/r8/service.py`，`r8/engine/semantic-composite/{match,semantic_plan,trade_preview}.py`，原有資料與檢查在 `r8/engine/`。還原後 `r8/knowledge/` 包含鎖定的 handoff.15 SQLite、GPT BrainPack、既有雙腦交接包。 |
| 失敗案例與離線證據 | [實機與重播對照](audit/EVIDENCE.md)、`v1.5.3/verification/`、兩版 `source/tests/`、`v1.5.3/tests/`。 |

## 從 Git 快照還原與驗收

需要 Python 3.10+ 和支援 `node:sqlite` 的 Node.js 22.13+。在 repo 根目錄執行以下命令。解包程式逐檔核對 SHA-256，也檢查原始保存包的兩份 `SHA256SUMS.txt`。它會保留內容不符的現有檔案並報錯。

```sh
cd airoom-review
python3 restore-review.py

(cd v1.5.2 && AIROOM_BUILD="$PWD/candidate" \
  AIROOM_PREVIOUS_BUILD="$PWD/fixtures/archived-v1.5" \
  node --test source/tests/*.test.*)

sh v1.5.3/verify-offline.sh
```

上述命令只使用本機資料、模擬模型及 v1.5.3 的 loopback r8 服務。相同流程的本次重跑結果在 [v1.5.2](audit/v1.5.2-handoff-rerun.txt) 與 [v1.5.3](audit/v1.5.3-handoff-rerun.txt)。原始輸出另存於 `v1.5.2/OFFLINE-TESTS.txt`、`v1.5.3/verification/final-suite.txt`。

原始 Worker 可由兩版自己的 `source/worker/build-v15.py` 重組。v1.5.2 的 `--production-base` 使用同版的 `fixtures/production-v1.5.1`，v1.5.3 使用同版的 `fixtures/v1.5.2`。每版第一個位置參數是同版的 `source/upstream/worker-1f34c.js`，第二個是新的本機輸出目錄。本次核對兩版重組的 Worker 入口、舊模組與 D1 結構檔都與封存檔逐位元相同。快照的執行與測試資料見原版各自的 README。

## 保存範圍

- 大型生成檔及封存資料放在 `packed/`，每個還原路徑及雜湊見 `packed-files.json`。可編輯程式碼直接保存在版本目錄。
- 原始端的正式 Wrangler 設定已替換為 `candidate/wrangler.toml.example`，省略實際部署指向。交接包含程式碼中的環境變數名稱及測試用假憑證；未納入 API 金鑰、Cookie 值、存取碼、部署密鑰、正式 D1 備份或正式帳本。遊戲目錄 SQLite 與正式 D1 是不同資料來源。
- v1.5.3 的封存資料具備可取得的 GPT BrainPack 與雙腦交接；小克手機端未匯出的獨立 BrainPack 不在保存包。接入正式環境尚需可用的 r8 服務，Worker 支援 `AIROOM_R8` 或已驗證的 HTTPS 綁定。
- 本次交接沒有部署、重新訓練、變更應用功能或付費模型呼叫。

原始輸入封裝 SHA-256：v1.5.2 `a067b0035a2b5764d698cf5e63d292ecd13bccb52606bfa61c80b9ee969b698e`，v1.5.3 `1a057324255e99550cae0b60334056d9767c8e95a7bfb347216981603eae942a`。
