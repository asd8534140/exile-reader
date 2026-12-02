# AIROOM v1.6 發布候選包（第 7 輪「發布前最終收尾」）

基底：`origin/work/airoom-v167-item-catalog` @ `9911244`。完整候選 patch：`airoom-release-candidate.patch`（全部增量合併，基底→候選）；本輪增量：`airoom-round7.patch`。
凍結的 v1.5.3 `worker-v1.5.mjs` 被 .gitignore 排除，需自行放到 `airoom-review/v1.5.3/candidate/`；建置後 `worker-v1.5.mjs` SHA-256 = `88b852a6635b211449e2414c9940fb0a29b2021aaf3291eb9be4e80e01f2f306`；候選 patch 的 SHA-256 = `1ae4b0c039dfde332b44a0e244d07b0a16a38c9405be7a8fdf7e1ef7ab0d7f37`。
零付費 API 呼叫、未部署、未合併 main、未動正式資料庫。

## 六項修正
1. **官方結構化輸出**：移除 assistant 預填與手動補 `{`；Claude 請求改帶 `output_config.format={type:"json_schema",schema:STUDIO_RESEARCH_SCHEMA}`（`additionalProperties:false`，欄位 m／l／q）。
2. **截斷與錯誤**：維持單行精簡 JSON 與 1000 token 上限。`max_tokens`→`response_truncated`；`end_turn/stop_sequence/stop` 以外的 stop_reason→`response_incomplete`；無效 JSON→`invalid_json`；HTTP 400／連線錯誤→`api_error`。五種情況測試皆確認資料庫零寫入。
3. **自動入庫語意核實＋防撞**：除 ID 在正式資料、數字一致、套得上裝備外，新增「別名證明」：把片段當成玩家明示別名，讓原解析器重跑，必須得到一模一樣的搜尋才入庫（不一致→`semantic-unverified`）。寫入是單一 batch：先清同樣板的 AI 舊列（玩家列不碰），再 `INSERT … WHERE NOT EXISTS(玩家確認列)` ＋ upsert 只更新非玩家列；玩家同時確認時一列都不蓋。另修記憶查詢優先序：玩家確認（通用或專屬）一律勝過 AI 研究列，同來源內專屬勝過通用。
4. **魔符精確化**：保留「+1藍球／綠球／紅球／幽魂的魔符」固定傳奇魔符對應；單寫「魔符」不再等同所有項鍊，直接本機追問是哪一種（0 次模型呼叫、不搜尋）；分欄位輸入同理回傳 problems。官方市集的通用魔符類別條件離線無法核實，標為待確認。
5. **遷移鎖憑證（fencing）**：每個持有者用 `running:<時間>:<隨機碼>` 憑證；接手後舊憑證失效。每一步（改名、建表、複製、標 done）前核對憑證，複製與標 done 的 SQL 本身帶憑證條件（`WHERE EXISTS(…v=憑證)`／`UPDATE … AND v=憑證`），舊持有者不能複製資料、也不能把標記寫成 done。
6. 本包。

## 回歸結果（乾淨基底套用候選 patch 後重跑，建置產物與工作樹逐檔相同）
- `node --test tests/research.test.mjs tests/merge-guard.test.mjs`：62 項、61 通過、0 失敗、1 跳過（既有的選擇性案例）。
- Chromium：classified-fields、follow-up、market-state、memory、single-box 五支全 PASS，皆零模型呼叫。
- 本輪新增測試：結構化輸出請求形狀（無預填、json_schema、1000 token）；五種失敗不寫入；玩家與 AI 並發寫入；遷移鎖被接手後舊持有者不能複製／完成；魔符追問；別名證明失敗不入庫。

## 資料庫遷移與回滾
遷移（程式第一次碰記憶庫時自動做，單次、可重入）：
1. 建 `airoom_classified_meta`，標記 `terms_scope_v2`：無→搶 `running:<ms>:<碼>`；逾時 60 秒可接手。
2. 舊表（沒有 `scope` 欄）改名 `airoom_classified_terms_v1_backup`。
3. 建新表（主鍵含 `scope`），把備份複製進去（`INSERT OR IGNORE`，scope 取規則內的 scope，舊列沒 source 視為玩家確認）。
4. 標記改 `done`；之後永遠不再匯入備份（清空記憶不會讓舊資料復活）。
舊表保留為備份，沒有任何資料被刪。

回滾（需同時把 Worker 改回 v1.5.3；新表 PK 含 scope，舊程式不能和新表共存）。已在 node:sqlite 測過（`airoom-rollback-test.mjs`）：
```sql
BEGIN;
INSERT OR IGNORE INTO airoom_classified_terms_v1_backup(realm,slot,term,anchor,rule,catalog_version)
  SELECT realm,slot,term,anchor,rule,catalog_version FROM airoom_classified_terms
  WHERE scope='' AND COALESCE(json_extract(rule,'$.source'),'player-confirmed')='player-confirmed';  -- 保留遷移後玩家新教的通用規則
DROP TABLE airoom_classified_terms;
ALTER TABLE airoom_classified_terms_v1_backup RENAME TO airoom_classified_terms;
DELETE FROM airoom_classified_meta WHERE k='terms_scope_v2';
COMMIT;
```
注意：專屬裝備範圍（scope≠''）的規則與 AI 研究列在回滾後不保留（舊表不支援）；要保留請先匯出新表。

## 已知未解決
- 官方市集有沒有通用「魔符」類別條件離線無法核實（已改追問）。
- 力量／敏捷／智慧％ 是否只在腰帶未核實；「+2持續」無官方 ID；「+1藍球的魔符」對應固定傳奇（反芻鳥魔符）請審查官確認。
- 未在實機／正式環境驗證（未部署）。
