# AIROOM v1.6 發布與回滾

這個手動工作流固定使用 [PR #41 的免費候選 096319a](https://github.com/asd8534140/exile-reader/pull/41)。`096319a-workers.tar.gz` 只含兩個已建好的 Worker 模組；上傳前會把原檔與 PR 保存的 SHA-256 比對。Runner 不建置應用、不啟用 r8、不執行 SQL，也不使用正式模型。

## 手機設定

確認 [GitHub 帳戶 Usage](https://github.com/settings/billing/usage) 還有 Actions 內含額度，並在 Cloudflare 確認隔離 Worker 使用 Workers Free。隔離 Worker 須為同帳戶內已存在的 Worker，與正式版使用相同的相容日期及旗標。隔離環境需要獨立且已初始化的 `DB`、自己的 `ROOM_TOKEN` 和可用的 workers.dev 網址。

在 [Actions Secrets](https://github.com/asd8534140/exile-reader/settings/secrets/actions) 的 Secrets 分頁設定：

| 名稱 | 填入內容 |
| --- | --- |
| `CLOUDFLARE_API_TOKEN` | 短效 Cloudflare API Token。只授予既有 `teach-room` 和隔離 Worker 的 **Individual Workers → Editor**。 |
| `CLOUDFLARE_ACCOUNT_ID` | 同一個 Cloudflare 帳戶的 Account ID。 |
| `AIROOM_ISOLATION_ROOM_TOKEN` | 隔離 Worker 自己的 `ROOM_TOKEN` 原值。 |

在同一頁的 Variables 分頁設定：

| 名稱 | 填入內容 |
| --- | --- |
| `AIROOM_ISOLATION_WORKER` | 既有隔離 Worker 名稱。 |
| `AIROOM_ISOLATION_URL` | 上述 Worker 的完整 `https://<worker>.<subdomain>.workers.dev` 網址。 |

直接在 GitHub Secrets 填寫。帳戶 ID、權杖和隔離存取碼不必放進工作流輸入或 Git 檔案。系統只讀取既有綁定，無須授予 D1 或路由編輯權限。

## 使用方式

從手機開啟 [AIROOM Actions](https://github.com/asd8534140/exile-reader/actions/workflows/airoom-v16.yml)，按 **Run workflow**，選 `main`。

| 操作 | 手機輸入 | 結果 |
| --- | --- | --- |
| `stage` | 勾選已確認隔離環境使用 Workers Free。 | 驗收先確認隔離 D1 與正式 D1 分開、隔離端沒有第三方模型金鑰及 r8。上傳並切換隔離 Worker，驗證 v1.6、複合交易查詢、未知條件追問及零模型用量。通過才上傳正式候選版本，正式流量仍由原版承接。 |
| `promote` | 填入成功 `stage` 的 **Run ID**，勾選確認變更正式流量。 | 從該成功工作流取得驗收紀錄，核對候選、D1 綁定、密鑰綁定、設定及目前正式部署，然後將流量切到紀錄中的候選。 |
| `rollback` | 使用**相同**的 `stage` Run ID，勾選確認變更正式流量。 | 確認現在運行的是該候選後，將流量還原到 `stage` 前的版本。沿用原路由、D1 及帳本。 |

Run ID 顯示在 `stage` 成功摘要中，也可從該次執行網址的 `/runs/<ID>` 取得。驗收紀錄保留 30 天，Cloudflare 版本仍須存在才能切換或回滾。

工作流沿用先前的 Cloudflare Upload Version API 和嚴格繼承。若正在分流，或最新草稿與繼承基準不一致，流程會停止，以免覆蓋其他操作。正式 Worker 的版本預覽須原本關閉。隔離驗收失敗時會嘗試恢復原隔離版本。若寫入請求逾時，先檢查 Cloudflare 的 **Deployments** 與 **Versions** 目前狀態再重試。正式回滾只切換 Worker 版本，無須回復 D1 資料。
