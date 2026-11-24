# Exile Reader（流亡查閱器 · Web 版）

給「手機 + GeForce Now 玩 Path of Exile 1（Steam 版）」用的交易查價器。

GeForce Now 的剪貼簿只能從手機傳進串流，不能從串流傳回手機。所以手機上的 App 讀不到遊戲裡按 Ctrl+C 複製的物品文字。
本專案的主要方案是讓剪貼簿留在雲端電腦：

```
遊戲中指著物品按 Ctrl+C → Shift+Tab 開 Steam Overlay → 內建瀏覽器開本工具 /o → Ctrl+V → 查價
                                                         │
                                                         └─(配對碼, WebSocket)→ 手機 PWA 顯示完整結果、細調詞綴
```

## 目前進度

| 階段 | 內容 | 狀態 |
|---|---|---|
| 0 | **環境驗證頁**（`probe/`）：測試 Overlay 裡的 paste 事件、焦點、WebSocket、SSE，以及配對碼 | ✅ 完成，**等你實測回報** |
| 1 | 物品文字解析器（Ctrl+C／Ctrl+Alt+C）＋單元測試 | 待開始 |
| 2 | 交易 API 代理（限流佇列、快取、User-Agent） | 待開始 |
| 3 | 查詢組合（詞綴對應 stat id、預設篩選） | 待開始 |
| 4 | Overlay 頁面 `/o` | 待開始 |
| 5 | 手機 PWA＋配對 | 待開始 |
| 6 | OCR 備用流程（含方案比較） | 待開始 |

> 第 0 階段的結果會決定主要方案。如果 Overlay 裡收不到 paste 事件，或連不上 WebSocket，後面的架構就要調整（例如改用輪詢，或以 OCR 為主）。

---

## 第 0 階段：環境驗證頁

### 它會測什麼

在 Overlay 頁面（`/o`）：

- 頁面載入後輸入框會不會自動取得焦點，切回 Overlay 時焦點會不會回來。
- 按 Ctrl+V 時有沒有收到 `keydown`、`paste` 事件；`clipboardData` 裡有沒有文字；如果沒有，瀏覽器原生貼上之後的 `input` 事件能不能拿到文字。
- 貼上的內容像不像 PoE 物品文字：有沒有 `Item Class:`／`Rarity:`、分隔線數量、是不是 Ctrl+Alt+C 進階格式、換行是 CRLF 還是 LF、是不是繁中客戶端的文字。
- `navigator.clipboard.readText()` 和 `execCommand('paste')`（只有按按鈕才測，不會自動觸發權限要求）。
- 環境：User-Agent、Chrome 版本、視窗與螢幕尺寸、DPR、語言、時區、localStorage、Service Worker、剪貼簿權限狀態等。
- 網路：`fetch` 往返時間、SSE 能不能收到 3 筆事件、WebSocket 能不能連線，以及 5 次 ping 的平均往返時間。
- 配對碼：頁面會向後端要一組 4 碼配對碼（30 分鐘有效），並透過 WebSocket 把「環境回報」和「最新貼上內容」即時傳給手機。

在手機頁（`/m/配對碼`）：

- 即時看到 Overlay 那邊的回報與貼上內容（WebSocket 連不上時，自動改成每 3 秒輪詢）。
- 「複製回報」按鈕：一鍵複製完整回報，方便貼回來給我。

### 部署（Cloudflare Workers，免費方案即可）

需要 Node.js 18 以上和一個 Cloudflare 帳號。

```sh
cd probe
npm install
npx wrangler login      # 第一次用才需要，會開瀏覽器登入 Cloudflare
npm run deploy          # = wrangler deploy
```

部署完成後會得到一個網址，例如 `https://exile-probe.<你的子網域>.workers.dev`。

- Overlay 用：`https://exile-probe.<子網域>.workers.dev/o`
- 手機用：`https://exile-probe.<子網域>.workers.dev/m/配對碼`

> 網址太長、在 Overlay 裡不好打字的話：可以在 Cloudflare 綁一個短網域（Workers → 設定 → 網域與路由），或把 `wrangler.toml` 的 `name` 改短一點。第一次輸入完網址後，也可以試試 Overlay 瀏覽器會不會記住上次的網址（這也是實測項目之一）。

本機測試：

```sh
cd probe
npm run dev             # http://127.0.0.1:8787/o 與 /m/配對碼
```

### 請幫我在 GeForce Now 上實測

1. 手機開好 GeForce Now，啟動 PoE1（Steam 版），進到遊戲。
2. 打開 Steam Overlay（Shift+Tab，按法見下一節），點下方的「網頁瀏覽器」，輸入部署好的 `/o` 網址。
3. 記下 Overlay 頁面上的 4 碼配對碼。在**手機的另一個瀏覽器分頁或另一支裝置**開 `/m/配對碼`。
   （如果手機切出 GeForce Now 會斷線，可以改用另一支手機、平板或電腦開這頁。）
4. 關掉 Overlay（再按一次 Shift+Tab），在遊戲裡指著一件物品按 **Ctrl+C**。
5. 再開 Overlay，**不要點任何地方，直接按 Ctrl+V**，看看大字狀態列有沒有變成「✔ 收到 N 行」。
6. 如果沒反應，點一下輸入框再按 Ctrl+V 一次；再試試「測試 clipboard.readText()」按鈕。
7. 用 **Ctrl+Alt+C** 複製同一件物品，再貼一次。
8. 在手機頁按「複製回報」，把內容貼回來給我。另外請告訴我：
   - Shift+Tab 你是怎麼按的（藍牙鍵盤、GeForce Now 虛擬鍵盤、其他輸入法）？
   - 第一次開 Overlay 有沒有反應？要不要重開遊戲？
   - Overlay 頁面上的字在手機串流畫面上看得清楚嗎？要更大還是可以更小？
   - 每次開 Overlay 時，瀏覽器會停在上次的頁面嗎？還是要重新輸入網址？

### 隱私

- 不需要、也不會要求任何帳號或 POESESSID。
- 貼上的物品文字只會暫存在該配對碼的 Durable Object 裡，用來轉發給手機頁；配對碼 30 分鐘到期後，資料會整個刪除。

---

## 在 GeForce Now 上開啟 Steam Overlay（初稿，待實測修正）

> 以下是目前已知的做法。各平台 GeForce Now App 的介面常有變動，請以你的實測結果為準，我會再更新這一節。

**基本操作**：在遊戲中按 **Shift+Tab** 開啟／關閉 Steam Overlay，再點畫面下方的「網頁瀏覽器（Web Browser）」圖示。

**藍牙鍵盤（最推薦）**：手機連上藍牙鍵盤後，GeForce Now 會把按鍵直接送進串流，Shift+Tab、Ctrl+C、Ctrl+V 都能正常使用。這也是查價流程最順手的方式。

**手機虛擬鍵盤**：

- 在 GeForce Now 串流中叫出鍵盤：點串流選單（畫面邊緣的選單按鈕），選鍵盤圖示。部分版本也支援三指點擊螢幕叫出鍵盤。
- 很多手機輸入法（例如 Gboard、iOS 內建鍵盤）**沒有 Tab 和 Ctrl 鍵**，所以按不出 Shift+Tab 和 Ctrl+C／Ctrl+V。
- Android 可以改用有完整 PC 鍵位的輸入法（例如 Hacker's Keyboard、Unexpected Keyboard），或用 GeForce Now 本身提供的特殊按鍵列（如果你的版本有的話）。
- iOS 的輸入法限制比較多，建議直接用藍牙鍵盤。

**第一次開 Overlay 沒反應**：在 GeForce Now 上，Steam Overlay 有時在遊戲第一次啟動時沒有掛上，按 Shift+Tab 沒反應。這時請**完全結束遊戲再重新啟動**（從 GeForce Now 重新開啟 PoE），通常第二次就能用。重開時也可以先在 Steam 的遊戲設定裡確認「在遊戲中啟用 Steam 介面」有打勾。

---

## 合規原則

- 只使用 Steam Overlay 內建瀏覽器，以及使用者自己提供的文字或截圖。
- 不讀取遊戲記憶體、不自動化遊戲操作、不在雲端電腦上執行或注入任何程式、不使用任何繞過 GeForce Now 限制的手法。
- 呼叫 GGG 官方 API 時會設定可識別的 User-Agent（含聯絡方式），並遵守 `X-Rate-Limit-*` 和 `Retry-After` 標頭。
- 物品解析與查詢邏輯參考 [Awakened PoE Trade](https://github.com/SnosMe/awakened-poe-trade)（MIT 授權）的做法，但會自行實作，不直接複製程式碼。如果之後有移植任何資料檔，會在 `THIRD_PARTY_NOTICES.md` 附上原授權全文。

Path of Exile 與相關名詞、資料為 Grinding Gear Games 所有。本專案與 GGG、NVIDIA、Valve 無關。

## 其他

`POE-Reader-Codex-v1.7.9-Lite.zip` 是先前的 Android 版（截圖＋OCR）原始碼，保留作為之後 OCR 備用流程的參考。
