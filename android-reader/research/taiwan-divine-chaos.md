# 台服神聖石／混沌石匯率

## 已驗證的台服來源

2026-11-26 查核，使用 [台服 CDN 的通貨交易所日誌](https://webtw.poecdn.com/api/currency-exchange/1795672800)。匿名 HTTPS 成功回傳 JSON，包含「巫影密會」及「標準模式」。查核的 14:00–15:00（台灣時間）巫影密會小時包，D/C 市場最低與最高比率為 206、230 C/D，神聖石成交量欄為 1,036。這是歷史樣本，使用圖片當下的匯率應重新查同服、同聯盟。

- 台服：`https://webtw.poecdn.com/api/currency-exchange/<hourUTC>`。沿用[官方歷史資料欄位](https://www.pathofexile.com/developer/docs/reference#currencyexchange)。國際 PC 使用官方文件的 `web.poecdn.com`，兩個 host 的資料分開。
- 僅取完整整點小時包，優先上一個結束小時。省去沒有時間戳的查詢，因為其起點可能是歷史第一筆。以回應市場中的精確聯盟名比對，從 market_pair 尋找 D/C 直接配對，不依陣列順序。C 為 `Metadata/Items/Currency/CurrencyRerollRare`，D 為 `Metadata/Items/Currency/CurrencyModValues`。
- 以 ratio 欄中的 C 除以 D，保留最低、最高及來源小時。兩邊皆為有限正數才計算。顯示「上個小時 · 1D ≈ X–Y C」並附時間；不要把區間叫成買／賣價或即時掛單。同一聯盟沒有樣本時維持未知，歷史快取需標時間。
- [PoePricer 資料說明](https://www.poepricer.com/data-info/)另有台服的歷史匯率可供人工比較。其單值採最低有效比率優先，避免把它理解成成交平均或本 App 的即時匯率。

## App 接線

目前刷圖收益顯示匯率呼叫 ninjaMany；台服沒有得到同服匯率時保持未知。本輪不改收益介面。整合時台服從已驗證的 CDN 拿小時區間，國際服沿用既有路線，兩者各自以 realm＋league＋hour 快取。遇 HTTP 429 尊重 Retry-After。資料過期或聯盟已切換，勿直接拿舊匯率折算新的拾取。

若需求是當下可買的價格，同服交易頁的線上掛單才適用。現有 StashMarketAdapter 已有掛單的 C/個、賣家去重及最便宜樣本中位數；明確保留「即時掛單估值」與「交易所歷史區間」各自的來源與時間。在真的採用單值做 C/D 帳本轉換前，應先決定買入方向與估值規則，並與每筆交易一起記錄當時來源和時間。
