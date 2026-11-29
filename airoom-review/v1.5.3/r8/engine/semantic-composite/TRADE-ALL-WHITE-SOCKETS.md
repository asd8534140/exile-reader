# 全白插槽搭配精確總數

使用 handoff.15，父提交 `bd714f4db9eb666cf59e5e8c169d4f983ca5c3a8`；配對解析器以本紀錄所在提交為準。雙服凍結快照中的 `socket_filters.sockets` 支援插槽屬性。[Awakened PoE Trade 的國際服請求實作](https://github.com/SnosMe/awakened-poe-trade/blob/master/renderer/src/web/price-check/trade/pathofexile-trade.ts) 以 `socket_filters.filters.sockets.w` 送出白洞數。原型僅接受有已核對基底／類別及精確總插槽數的全白要求，將 `w`、總數 min 及 max 設同數，因此不依賴 w 是最少或恰好。連線仍用獨立欄位。特定數量白洞、混合色、未知總數或連線矛盾仍待確認。

[編年史插槽](https://poedb.tw/us/Item_socket) 說明白洞允許不同顏色寶石，並列出神殿腐化祭壇全白結果。白洞條件不自動加腐化旗標，也不從 PoB 詞綴池推定個別基底的製裝結果。未對兩服送出請求，目標服實際白洞匹配語意仍需查證。9 個新組合及負例，3 預覽、6 保留，另 23 個相關回歸。後續是核對紅綠藍、白洞單獨上下限及連線群組顏色的實際交易語意。
