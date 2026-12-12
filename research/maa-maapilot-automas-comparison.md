# MAA v6.23.3 / MaaPilot / AUTO-MAS 三專案研究（階段二，僅原始碼）

版本依據：MAA tag `v6.23.3`（2ad2c02）；MaaPilot main `4913457`（2026-12-12）；AUTO-MAS main `23ad861`（v5.7.0，2026-12-09）。
所有結論來自上述 commit 的實際檔案；標「未驗證」者為推論。接續 `maa-v6.23.3-source-findings.md`。

## 1. 授權與相容（已讀 LICENSE / pyproject）
| 專案 | 授權 | 備註 |
|---|---|---|
| MAA | AGPL-3.0 | |
| MaaPilot | AGPL-3.0-only（pyproject） | Python ≥3.12；釘版 MaaFw==5.13.0、numpy、cryptography 等 |
| AUTO-MAS | AGPL-3.0 + 補充條款（README） | 程式碼 AGPL；**圖片/圖示不在開源授權內**；再散布須保留版權與團隊聲明；Python ≥3.12,<3.13 |
結論：三者皆 AGPL，彼此程式碼可合併，衍生品若對外提供/散布須 AGPL 開源。**個人自用不觸發散布義務**；
若把整合成果放公開儲存庫即為散布，須以 AGPL 釋出並保留原作者聲明。AUTO-MAS 的美術資源不可搬。

## 2. MaaPilot（agent 橋接）
- 定位：給 LLM agent 用的 CLI（`maapilot …`）+ `AGENTS.md` + `.agents/skills/*/SKILL.md`。**程式薄、agent 厚**；定時/喚醒交給 harness
  （Claude Code/Codex 等的會話內定時），自己不做排程（CLAUDE_DEV.md 設計哲學 #1）。
- 工具面（docs/cli.md）：`screen shot/ocr`（唯讀，MaaFramework，不搶輸入）、`input tap/swipe/drag/press/seq`（`seq` 一次連線多步）、
  `maa <任務>`（經 maa-cli 或 `crew/maacore.py` 直接 ctypes 載入 MaaCore 子行程）、`copilot find/show`（prts.plus 作業站，對照練度）、
  `state`、`data`、`calc`、`goals`、`guard`（貨幣對賬）、`daily run/done`、`maa why`（從 asst.log 整理失敗事實）。
- **Token 節省機制（實際存在）**：日常由 `daily run` 以確定性程式編排，LLM 只在 (a) 定時醒來、(b) 某步失敗 handoff、(c) 結果彙報時介入；
  失敗時 `maa why`/`maalog.py` 只讀失敗時間段並整理成「事實」，避免 LLM 讀整份大 log；`screen ocr --find` 以正則只回需要的字。
- 重要限制：
  - **沒有肉鴿流程**。`maa_protocol.py` 的 `--params` 白名單含 `Roguelike` 參數，但 cli.md 的 `maa` 任務表、所有 skill 都沒有肉鴿
    （grep 僅命中 `maa_protocol.py` 與 `tests/test_policy.py`）。你先前「AI 自主打肉鴿」是在 `screen/input` 上逐步操作，
    這正是高 token 的做法，MaaPilot 本身沒為此優化。
  - 戰鬥用 `copilot`（作業）；主線/活動關「用作業」是其標準路徑（`maapilot-battle` skill），與 MAA copilot 原生一致。
  - 部署干員需 `input drag`，並要靠截圖逐步確認（cli.md 記載實測）→ 慢且耗 token，不適合戰鬥內迴圈。
- 可重用（皆 AGPL，可直接 import/複製）：`crew/maalog.py`（asst.log 時間段讀取與整理）、`crew/maacore.py`+`maacore_runner.py`
  （子行程載 MaaCore、收回調 JSON，**可直接丟 Roguelike 任務並拿到完整 AsstMsg 回調**，免經 GUI）、`crew/lock.py`（模擬器鎖）、
  `crew/overlays.py`/`nav.ensure_home`（彈窗關閉）、`tools/copilot_cmd.py`、`tools/maa_why.py`、`knowledge/maa_protocol.py`（任務參數白名單）。

## 3. AUTO-MAS（排程與無人值守）
- 定位：多腳本/多帳號管理與排程（FastAPI 後端 + 前端；`app/core/timer.py`、`task_manager.py`、`queue_cycle.py`），
  對 MAA 的代理在 `app/task/MAA/AutoProxy.py`（3217 行）。**驅動的是 MAA GUI**（讀 `debug/gui.log`，`AutoProxy.py:1247`），不是直接呼叫 MaaCore。
- 異常判定（`check_log`，`AutoProxy.py:2796+`）是**日誌關鍵字 + 停滯計時**：「任務出錯: 開始唤醒」→登入失敗、
  「请 ｢检查连接设置｣…」→ADB 異常、「未检测到任何模拟器」、記憶體不足專屬字串、`is_log_stalled` → 「MAA 進程超时」；
  MAA 自己的「任務日誌已超過…未更新」提示被**刻意排除於活動計時**（避免重置卡死計時，`AutoProxy.py:199-221`）。
  失敗時重啟模擬器/MAA 並重試，失敗截圖（`_take_failure_shot`）；另有通知、歷史、配置備份/回滾（`backup_archive.py`、`restore_service.py`）。
- 其他：`api/mcp.py`（fastapi-mcp，白名單暴露配置/排程接口給 agent）、`emulator_manager.py`（啟停模擬器）。
- 限制：沒有任何肉鴿專用邏輯（`app/` 內 grep roguelike/肉鸽 為零）；肉鴿只能當「使用者在 MAA GUI 排好的任務」被它排程與監控。
  其卡死判定針對 MAA GUI 日誌，對「肉鴿單局很長（數十分鐘）」需調長超時（參數名未逐項核對）。

## 4. 三者互補與重疊
| 能力 | MAA | MaaPilot | AUTO-MAS |
|---|---|---|---|
| 肉鴿決策/戰鬥執行 | ✅ 唯一強項 | ❌ | ❌（僅排程） |
| 無人值守排程/重啟/備份 | 弱 | 靠 harness 定時 | ✅ |
| 失敗事實萃取（給 LLM） | log 原始 | ✅ `maa why` | 部分（失敗截圖/狀態） |
| 作業站/練度對照 | 基礎 | ✅ | ❌ |
| agent 介面 | SingleStep/回調 | ✅ CLI+skills | ✅ MCP/HTTP |
| 模擬器互斥 | 無 | ✅ lock.json | 自有 emulator_manager |
**重疊風險**：MaaPilot 與 AUTO-MAS 各自管理「何時開模擬器/MAA」。**同一帳號只能一個排程者**（MaaPilot 文件也明寫）。
建議：AUTO-MAS（或 MaaPilot 的 harness 定時）二選一當排程；另一個只當工具庫。

## 5. 建議架構（零 token 掛機 + 盤後改進）
1. **執行層**：MAA 原生肉鴿（`_custom.json` 覆蓋；2 倍速沿用 MAA 內建）。排程用 AUTO-MAS（成熟、含重啟與備份），
   或用 MaaPilot 的 `crew/maacore.py` 直接跑 Roguelike 任務並收完整回調（較輕，便於自建監控；需自己補排程）。
2. **觀測層（零 token）**：以 MaaPilot `maalog` 思路 + MAA 回調（`StageInfo`、戰鬥/招募事件，見 callback-schema）+ MAA 自己存的
   `debug/roguelike` 截圖（`RoguelikeDebugTaskPlugin` 在 `ExitThenAbandon`/`GamePass`、任何 ProcessTask 錯誤時存圖）
   → 每局產出結構化 JSON（主題、層、關卡、結果、漏怪、耗時、藏品、陣容）。
3. **盤後層（耗 token，批次）**：agent（Claude Code/Codex，用 MaaPilot 的 AGENTS.md/skills 風格）只讀整理好的 JSON，
   產出 `recruitment_custom.json` / `autopilot/<關>.json`（補寫 7 個無作業關）/ `shopping_custom.json` 修改提案；
   以 git 版本化，統計驗證（ABAB）通過才升級。
4. **回滾**：沿用 AUTO-MAS 的配置備份概念；覆蓋層以「檔案雜湊 + 版本標籤」啟動前自檢，失敗退回上一版或純原版。
5. 肉鴿不要走 MaaPilot 的逐步 `screen/input` 路徑；那條路徑只留給「MAA 完全不認得的畫面」的罕見救援。

## 6. 戰術知識共用（主線/活動/肉鴿）
- 主線/活動：MAA copilot 作業格式（`docs/zh-cn/protocol/copilot-schema.md`）以**幹員名**為鍵；MaaPilot 的 `copilot find` 已做作業↔練度對照。
- 肉鴿：autopilot 以**組(group)**為鍵（見階段一報告）。共用層可建立「幹員→組」映射（自各主題 recruitment.json 反推）
  與「關卡地塊標籤」（`Arknights-Tile-Pos/overview.json` 4377 關，含主線/活動/肉鴿同一地圖資料），
  使戰術單位統一為 (關卡ID, 地塊, 角色標籤, 擊殺區間)。主線作業可轉成「組化」草稿，但**需人工/驗證**，不應宣稱自動等價。（推論，未實測）

## 7. 未驗證 / 待查
- MaaCore 回調中可用於即時漏怪/擊殺統計的欄位（需讀 callback-schema 與 BattleHelper 實作）。
- 安裝包 Log 與資源差異（等壓縮檔）。
- AUTO-MAS 對肉鴿長時間單任務的超時參數與 `RunTimeLimit` 類設定名稱。
- MaaPilot `crew/maacore.py` 對 Roguelike 任務參數是否有額外限制（目前僅確認 `--params` 白名單含 Roguelike；`maa` 任務表未列）。
- 2 倍速：MAA 戰鬥 plugin 內切換位置未逐行確認。
