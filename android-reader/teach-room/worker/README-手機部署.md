# 教學聊天室：Cloudflare 免費版部署（只用手機瀏覽器）

> **誠實說明**：下面的步驟與免費額度來自 GPT 讀官方文件後的整理（2026-11-28 查閱）；**我自己沒讀到官方頁（本環境連不上），也沒有在手機 dashboard 實際操作過**。Cloudflare 介面可能和文字略有不同，卡住就截圖給我。這個版本**全程 Mock、零費用、真實 API 關閉**。

## 免費額度（官方，GPT 引述）
- Workers Free：100,000 次請求／日、CPU 10 ms／請求（等待外連不算）、128 MB 記憶體、每請求 50 個子請求、腳本 3 MB（本檔約 24 KB）。
- D1 Free：每日讀 500 萬列、寫 10 萬列、總儲存 5 GB。本程式每個請求約寫 3 次（nonce、限流、內容），聊天用量遠低於上限；**這是設計判斷，不是實測**，部署後會量測。

## 你要做的（約 15 分鐘）
1. 用手機瀏覽器註冊／登入 Cloudflare（免費帳號）。
2. **建立 D1**：Storage & databases → D1 SQL database → Create database → 名稱 `teach-room-db` → 進 Console → 貼上 `schema.sql` 全部內容 → Execute。
3. **建立 Worker**：Workers & Pages → Create application → Start with Hello World → 名稱例如 `teach-room` → Deploy。
4. **綁定資料庫**：該 Worker → Bindings → Add binding → D1 database → 變數名稱填 **`DB`** → 選 `teach-room-db` → Add binding。
5. **貼程式**：該 Worker → Edit code（`</>`）→ 刪掉範例 → 貼上 `worker.js` 全部內容（單檔）→ Deploy。
6. **設秘密**：Settings → Variables and Secrets → Add → 類型選 **Secret**：
   - `ROOM_TOKEN`＝你在聊天室用的密碼（自訂、夠長）
   - `ADMIN_TOKEN`＝另一組隨機長字串（**給小克離線同步用，不要和密碼相同**）
   → Deploy。秘密儲存後不會再顯示。
7. 開啟 `https://teach-room.<你的子網域>.workers.dev`（官方預設 HTTPS；程式也會把 http 轉成 https），輸入密碼。
8. **給小克 ADMIN_TOKEN**：我會用安全表單向你要（金鑰不會出現在聊天裡、不進 repo／APK）；屆時需要把你的 workers.dev 網域加入我這邊的網路允許清單（我會用工具申請，你點同意即可）。

## 小克離線同步（我在工作階段做）
`ROOM_URL=... ADMIN_TOKEN=... TOOLS=... python3 android-reader/teach-room/sync_admin.py`
取回新問題 → 用 App 解析核心解析＋找官方候選 →（Mock 或真實模型提案／審查）→ 你確認後 → 官方清單＋解析核心＋全部回歸驗證 → 回寫。**未驗證的規則不會出現在規則包，所以 App 不會生效。**

## 匯入 App
聊天室「規則包」→ 複製文字 → App：幫我找 → 已教過的詞／匯入規則包 → 匯入規則包（讀剪貼簿）。只收驗證過且 App 認得的詞；內建詞不被覆蓋；你自己教的詞優先；新版規則包會移除已撤銷的詞。

## 更新 Worker（新版功能要重新貼一次程式）
- 2026-11-29 版新增：規則包上限 5000＋count／total（App 收到不完整的包會整包拒絕）、`GET /api/cases`（App「教學進度」用：最近 30 個案件與規則狀態，**只讀、不含撤銷碼與證據**）。
- 步驟：Worker → Edit code → 全選刪除 → 依序貼上 `worker.min.part1.txt`、`worker.min.part2.txt`（或整份 `worker.js`）→ Deploy。D1 不用動（沒有改資料表）。
- **回復**：Worker → Deployments → 選上一個版本 → Rollback（或重新貼上一版的檔案）。資料庫內容不受影響。
- 舊版 Worker 也能用：App 的「教學進度」會顯示「聊天室回應 404」，其餘功能照常。

## 真實 API（目前關閉）
需要：`ROOM_REAL_API=1` 與 `OPENAI_API_KEY`、`OPENAI_MODEL`、`ANTHROPIC_API_KEY`、`ANTHROPIC_MODEL`（金鑰用 Secret），並用管理介面填入官方價格（`POST /api/admin/price`，需核實日期＋網址）。缺任一項會**明確報錯，不會假裝**。首輪總預算 US$5（兩家各 2、預留 1）；先預留再結算、失敗也計帳、不自動續費。**啟用前我會先請你確認實際試跑。**

## 檔案
`worker.js`（單檔 Worker＋手機頁面）、`schema.sql`、`index.html`（頁面原始碼，改完跑 `embed.py`）、`worker.test.mjs`（16 項）、`dev-server.mjs`／`d1-shim.mjs`（本機以 node:sqlite 模擬 D1 測試；不是正式部署）。
