# 流亡查閱器查詢伺服器

對應流亡查閱器 v1.4.0。部署檔預設將付費 AI 關閉，免費查價與用量查詢可各自運作。這個套件尚未部署。

## 免費查價

1. 使用 Cloudflare 可用方案部署這個資料夾。在有 Node.js 的終端機執行 npx wrangler login 和 npx wrangler deploy。請先確認選用方案的用量條款。
2. 產生隨機連線碼，例如 node -p "require('node:crypto').randomBytes(32).toString('base64url')"。用 npx wrangler secret put READER_TOKEN 寫入伺服器，並把連線碼放進 App 的「AI 設定」。
3. 透過 npx wrangler secret put NINJA_CONTACT 設定一個可公開聯絡的專案網址或電子郵件。伺服器會依 poe.ninja 的要求把它放進使用者代理資訊。
4. App 的伺服器網址使用部署網址加上 /ask。保留 App 的付費 AI 確認欄未勾選。現在查價可在浮窗顯示支援分類的國際服行情；官方市集仍可用來看該服掛單。

App 也能直接打開三個查價來源，這項功能可在未設定伺服器時使用。poe.ninja 資料是國際服參考行情，非實際成交價或台服價格。此版本行情端點支援有對應英文名稱的傳奇防具、傳奇飾品與命運卡。稀有裝備先比對基底，個別詞綴仍需在市集調整。

## 收到使用者確認後才啟用 AI

1. 在 OpenAI API 專案的 Limits 設定月度支出上限，開啟 Enforce a hard limit。建議使用此 App 專用專案，限制模型為 gpt-6-luna。OpenAI 的計量可能延後，伺服器會另在送出前扣住預算。
2. 用 npx wrangler secret put OPENAI_API_KEY 將 API 金鑰放到伺服器 Secrets。App 僅存連線碼。別把 API 金鑰貼到聊天或 App。
3. 在 wrangler.toml 確認 AI_MONTHLY_BUDGET_USD，預設 3。只在使用者確認啟用後把 AI_ENABLED 設為 "true"，再重新部署。
4. 使用者在手機「AI 設定」選本月預算，勾選同意使用付費搜尋並儲存。App 的選擇可下調伺服器上限；調高伺服器上限需要明確同意並更新伺服器設定。
5. 在「查看用量與歷史」確認伺服器回報。測試單筆正式 AI 查詢將產生 API 用量。

## 預算與隱私

- 月度選項 US$0、US$1、US$3、US$5、US$10。預設 US$3。每日可用金額為月預算的十分之一，每天最多送出 50 次，按台灣時間計算。
- 每次先在 SQLite Durable Object 交易內保留 US$0.002。已確認用量後依 token 更新；逾時、無用量資訊或服務中斷時保留預扣，避免誤算成零。一次最多送出一個付費請求。單次預留不足、達日上限或月上限會在向 OpenAI 送出前攔截。
- gpt-6-luna 使用有上限的文字輸入與最多 700 個輸出 token，關閉網頁搜尋付費工具，不自動重試。按照 2026-11-24 查核的標準費率估算，輸入以較高的快取寫入費計預算。調整模型、用量限制或費率時要一起重新驗證預留額。
- 配額報表顯示當月用量估算、保留額、剩餘額和最近 30 筆。歷史包含補查文字與費用狀態。模型收到查詢文字和已取得的公開 PoEDB 摘錄；手機筆記與圖片由本機保存。快取可跨相同查詢重用，最長六小時，按台灣日期區隔。
- 查價走完全獨立的免費路由，不會使用 OpenAI。版本或掉落問題沒有可比對的版本及對應條目時，會在 App 和伺服器攔下。

## 來源文件

- [OpenAI API 專案支出上限](https://help.openai.com/en/articles/9186755-managing-projects-in-the-api-platform)
- [gpt-6-luna 費率](https://developers.openai.com/api/docs/models/gpt-6-luna)
- [Cloudflare Durable Objects SQLite](https://developers.cloudflare.com/durable-objects/api/sqlite-storage-api/)
- [poe.ninja 公開行情 API](https://poe.ninja/docs/api)

## v1.7.3 圖片辨識

使用原有 HTTPS 閘道、連線碼、啟用開關與用量帳本。需更新部署此版本，舊閘道不會回報 vision 能力。沒有新的金鑰設定。部署後 `/usage` 的 `vision` 與 `enabled` 都需為 true，手機也需手動啟用付費 AI 及非零預算。

`POST /vision` 僅接收確認過的 PNG 裁圖。限制 1024 px 長邊、1.05 MB 圖檔；傳送到 OpenAI Responses API 的 GPT-4.1 mini 固定版本，使用 JSON Schema。費用以原帳本控管，預扣 US$0.01 後按回傳 token 結算。閘道不把圖片或模型結果寫入帳本或快取，OpenAI 請求使用 `store: false`。帳本歷史只記「AI 精準辨識」、時間、狀態和金額。

離線測試 `node android-reader/ai-gateway/vision.test.mjs <裝備裁圖.png>`。測試替代網路層，不接觸 OpenAI 品質評估或付費。
