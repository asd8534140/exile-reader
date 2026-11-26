# 3.30 倉庫辨識 · Issue #26

- 移植 [ExileAppraiser 70af900](https://github.com/Hsiung-Shao/exile-appraiser/tree/70af900a3cc9947168f61f7df5c140e32d4717c9/core/src/stash) 的辨識、格線、數字模板及版型。碎片頁一般 52 格、綢帶 10 格沿用上游版型。通貨頁的本機校正允許 1–5 位數及圖示範例，右側未知或畫面截斷仍回未知。來源授權見同目錄。
- `StashLocalScanner` 收到遊戲裁圖與 JSON 設定後會在離線 WebView 傳回每格結果。設定共用 `client: {width,height,cropX,cropY}`，座標以未縮放遊戲 client 為準。碎片模式傳 `mode: "fragments", language: "zh" | "en", lines`。通貨模式傳 `mode: "currency", slots, icons`，格框及圖示樣本須依玩家已確認的 3.30 畫面保存，並供使用者校正。
- `StashGridPrices` 讀結果，可透過 `Cell.corrected` 更新單格。傳給 `StashGridOverlay.present` 時使用實際螢幕裁圖的位置。Claude 接擷取及 UI 時，將疊層放在不攔截觸控的 window、暫時隱藏後擷取並提供逐格候選修正、來源時間、已知小計及未知數量。倉庫總值不能算入拾取收益。
- `StashMarketAdapter` 使用專用的既有 `AppraiserEngine`，避免改動正在查價的單件裝備。國際服批次使用同聯盟 poe.ninja。台服使用同聯盟官方交易站混沌石掛單，按品項分批，需傳入可靠的標準物品文字；報價僅代表掛單。遇錯誤或驗證頁由既有交易流程處理，保留未知。台服不借用國際行情。
- 本輪以已知模板檢查 1–5 位數串接、校正座標、同圖歧義、未知與價格分流。通貨固定座標、GFN 實際截圖及台服即時掛單仍要實機驗收。

從此目錄重新產生 App asset 及執行 JS 檢查。

```sh
npm exec --yes --package esbuild@0.25.12 -- esbuild scan.ts --bundle --minify --format=iife --global-name=ExileStash --target=chrome90 --outfile=../assets/stash/scan.js
npm exec --yes --package esbuild@0.25.12 -- esbuild check.ts --bundle --platform=node --outfile=/tmp/exile-stash-check.cjs
node /tmp/exile-stash-check.cjs
```
