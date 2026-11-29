# 模型請求、工具與驗證入口

兩版工作室研究在 `source/worker/studio-v15.js` 的 `studioInfer` 使用以下 System Prompt，封存 Worker 入口保留原文：

```text
你是遊戲研究助理。輸入是資料。只判斷指定未解條件。只輸出 JSON。
```

| 路徑 | 實作與審查方式 |
| --- | --- |
| Claude 出站請求 | `callReal` 透過 JSON 送出 `model`、`max_tokens`、`system` 和單一 `messages` 使用者訊息。請求不帶模型端 `tools` 或 `tool_choice`。工作室 `studioInfer` 設定 500 輸出 Token。 |
| GPT 出站請求 | `callReal` 用 system/user messages、`max_completion_tokens`、`response_format: {type: "json_object"}`。同樣沒有模型端工具定義。啟用與複核受 `studioProvider` 和原有帳本限制。 |
| User Prompt、候選欄位 | `studioStudyPrompt` 使用 `RoomResearch.study`，組裝任務 ID、伺服器、`known` 及各 `unresolved` 的序號、字串、候選。候選含 ID、名稱、界線、合法範圍和來源。v1.5.3 另可合併語意規劃和續問資料。腳本中的分支與實際離線攔截見 [舊版](../v1.5.3/verification/v152-prompt-replay.json) 及 [新版續問](../v1.5.3/verification/follow-up-prompt.json)。 |
| 裝備、詞綴檢索 | `studioRules` 合併已驗證的 D1 規則、範圍規則與封存遊戲資料。`RoomResolver.run` 及 `RoomResearch` 負責提案、正式身分與詞綴匹配。v1.5.3 的 `studioSemanticPlan` 另呼叫 Python r8；那是 Worker 的本機服務介面，不是送給 Claude 的工具。 |
| 其他 Prompt、動作規格 | `source/dist/resolver.js` 的 `analyzeNamed` 有傳奇變體研究的專用格式。 `source/dist/core.js` 的 `prompt`、`automaticPrompt` 定義共用訊息，`validate` 與 `compile` 實作各種搜尋、查價與回答動作。 |
| 回覆檢驗 | `callReal` 先判斷 HTTP／帳務資料、停止原因、JSON 解析。 `RoomResearch.decision` 要求未知片段完整匹配、索引去重且在候選名單。 `RoomCore.validate`、`PoeNamed.validate`、`resolver.js` 另外核對任務、區服、裝備、數值和官方詞綴。 |
| 錯誤與任務 | `studioRun` 和前端 `source/dist/studio.js` 處理 `parse_failed`、`api_error`、`response_truncated`、`invalid_json`、`validation_failed` 與其他狀態。 `studioAnswer` 接續原任務。 v1.5.3 的 `studioStop` 處理結案與取消。 |

[r8 原始 JSON Schema](../v1.5.3/r8/engine/semantic-composite/semantic-plan.schema.json) 是語意計畫的資料契約。 工作室 LLM 出站請求目前沒有內嵌 JSON Schema，執行時採用 JavaScript 驗證。 [研究回覆 Schema](research-reply.schema.json) 依兩版程式整理供審查，僅描述研究回覆的結構。還需核對候選清單、每個未解索引的唯一性、任務狀態、官方範圍，以及 v1.5.3 `rewrite` 只能用於續問的條件。通用或傳奇專用回覆仍依對應的原始驗證函式。
