# 雙 AI 交接檔（給 GPT 審查、給 Claude 回歸重用）

只放**經授權、可分享、已去識別**的結構化規則。**禁止**提交：私有聊天內容、密碼／金鑰、受限語言包、使用者個資。

- `verified-rules.jsonl`：離線驗證通過的規則（每行一筆）。
- `review-queue.jsonl`：未通過／隔離／待審（含原因）。
- 由 `teach-room/sync_admin.py` 在驗證回寫時自動追加；撤銷／替代以新增一筆 `status: revoked|superseded`（`revoke_or_replace` 指向 `rule_id`）表示，**不改舊紀錄**（可追溯）。

欄位：`schema_version`、`rule_id`（詞＋kind＋value 的雜湊）、`concept`、`aliases`、`scope`（kind＋realm）、`official`（官方 stat id 或選項）、`comparison`、`source`（聊天室案件編號＋句子）、`tests`（範例句與回歸題數）、`verified_by`（驗證工具、repo commit、審查結論）、`status`、`reasons`、`revoke_or_replace`。

已知限制：使用者在聊天室按的「撤銷」目前不會自動寫進這裡（Worker 版尚未提供管理端匯出），要由小克於下次同步手動補一筆 revoked。
