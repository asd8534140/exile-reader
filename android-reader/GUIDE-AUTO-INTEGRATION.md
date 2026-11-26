# 公開攻略自動讀取 · Issue #20

`GuideSourcePanel` 放入既有攻略浮窗的滾動區，並傳入 `GuideReaderPanel.Actions`。使用者開啟攻略時讀取目前選取的公開 Mobalytics 頁面。元資料、實際文章區塊及階段來自 HTML；重導、伺服器拒絕存取或解析失敗時，保留原站與手動貼入。

- 切換階段只更新所選的 variant 參數，並確認伺服器傳回相符階段後才顯示文字。只在原站公開欄位取得可用分享碼時出現 PoB 按鈕。
- 同一分享碼可包含多組機體。接 `importGuideStage` 後用 `GuideAutoReader.matchingLoadout` 從作者的階段標記選建置內對應的天賦、技能及裝備組。回傳 -1 代表應保留原選擇並讓使用者挑選。請保留機體實際天賦版本。
- 實測正火指定頁與 Lvl 81–90 頁。兩者使用同一個分享碼 `Ba_RuRYb0Y_f`（數字 0）；內含 10 個樹配置。兩階段對應不同樹，現存分享碼的階段樹標為 3_29。讀取 3.30 攻略標題不能當作機體樹版本。
- 文章資料只在目前閱讀畫面保留。Maxroll、Pohx 等先沿用原站與貼上備援。 [指定正火攻略](https://mobalytics.gg/poe/builds/pohx-righteous-fire-chieftain?ws-ngf5-f7d82102-7e77-4a44-ad24-33b67e8ae7bf=activeVariantId%2Ce5b01b0b-a9b6-489f-ac93-b1f249a39686) · [Mobalytics 條款](https://mobalytics.gg/terms/)
