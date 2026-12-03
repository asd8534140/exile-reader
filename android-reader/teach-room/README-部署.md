# 教學聊天室（第一版原型）

**狀態（誠實版）**：本機端到端原型完成，**全程 Mock、零費用、沒有呼叫任何真實 API、沒有部署到任何地方**。
真實模型、雲端部署都還沒做，原因見「阻礙」。

## 它做什麼
1. 水水打一句話 → App 的解析核心先解；**解得出來就免費結束**（不問 AI）。
2. 有不認得的詞 → 開案：提案模型只能從「官方候選」挑（可棄權）→ 審查模型獨立審一輪。
3. 水水只確認意圖（對／更正一次）。更正過一次仍不對 → 隔離。
4. 離線驗證：官方詞綴／選項存在、App 規則格式接受、範例句重新解析、**全部 62 題回歸＋任何既有題都不退步**、與已驗證規則衝突則隔離（不覆蓋）。
5. 通過 → `verified_rule` → 版本化規則包（與 App `LearnedTerms` 格式相容：`{"v":1,"terms":[{t,k,v,l}]}`，另帶 meta），可用撤銷碼撤銷。

## 檔案
- `room.py` 伺服器＋流程（只用標準函式庫＋Java 工具）；`static/index.html` 手機版單頁聊天室
- `budget.py` 費用上限（先預留再結算；未知價格拒絕；失敗也計帳；首輪總 US$5：openai 2、anthropic 2、預留 1）
- `providers.py` Mock／OpenAI／Anthropic 官方 API 介面；**預設 Mock**
- `prices.example.json` 價格檔格式（必須填官方當前價格＋核實日期＋網址才可呼叫）
- `tests/TeachVerify.java`（離線驗證工具）、`test_room.py`（16 項測試）

## 在電腦上跑（我在工作階段做的）
```
TOOLS=<含 json.jar android-compile.jar jsoup.jar 的目錄> ROOM_TOKEN=<自訂密碼> python3 android-reader/teach-room/room.py
TOOLS=... python3 android-reader/teach-room/test_room.py        # 16 項測試，約 1 分鐘
```
手機瀏覽器開 `http://<主機>:8787/`，輸入密碼（API 需要密碼＋時間戳＋一次性 nonce，5 分鐘過期、不可重放、每分鐘 30 次）。

## 啟用真實 API 的條件（缺一項就自動退回 Mock）
`ROOM_REAL_API=1`、`OPENAI_API_KEY`/`ANTHROPIC_API_KEY`、`OPENAI_MODEL`/`ANTHROPIC_MODEL`、`prices.json` 有該模型的官方價格。
金鑰只放主機環境變數／雲端 Secrets，**不進 repo、APK、聊天**。每次呼叫前先預留「最大輸入＋最大輸出（含推理）」費用，超過上限直接拒絕；失敗與重試照樣計帳；不自動續費；兩模型最多各一輪。

## 阻礙（需要決定／協助）
1. **驗證需要 Java 解析核心**，無法放進 Cloudflare Workers 這類 JS 環境。可行分工：Worker（或任何免費主機）負責聊天、佇列、模型呼叫、費用熔斷、金鑰；**驗證由我在工作階段離線做**（取回「已確認」案件 → 跑 `TeachVerify`＋回歸 → 回寫 verified／quarantine）。這個 Worker 版本還沒寫。
2. 我在這個環境無法登入 Cloudflare／申請 API 金鑰，**雲端部署與金鑰設定需要水水在手機上操作**（步驟會在 Worker 版完成後附上）。
3. 真實 API 的模型 ID 與當前價格需要核實（我沒有驗證過任何一家的現價，所以 `prices.json` 沒有數字）。
4. App 端「匯入規則包」入口尚未做；目前 App 內只有 `LearnedTerms`（SharedPreferences）。規則包格式已相容，之後只需加一個匯入／撤銷畫面。
