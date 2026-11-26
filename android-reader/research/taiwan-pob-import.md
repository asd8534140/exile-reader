# 台服 PoE1 角色匯入 PoB

查核 2026-11-26，針對 Android 流亡查閱器 v1.26.1 開發版。

## 手機可用路徑

1. 在外部瀏覽器開啟[流亡編年史角色匯入](https://poedb.tw/tw/account)，選「登入 台服 帳號」。由台服授權頁完成登入。
2. 回編年史選自己的角色，複製匯出碼或 PoEDB PoB 分享網址。
3. 流亡查閱器的 PoB 頁貼上。現有 PobSources 支援 poedb.tw 的分享碼網址，PobCode 讀天賦、技能和裝備組。帳號授權與 App 的分享碼輸入是兩個步驟。
4. 手機驗收時應比對同一角色的昇華、樹版本、至少一個插槽、寶石等級與一件稀有裝。可用無個資的分享碼回報差異。

既有的編年史公開分享碼樣本已由現行 PobSources／PobCode 讀出各一組天賦、技能與裝備；分享碼路徑的 JVM 回歸也通過。編年史公開入口可讀，台服登入按鈕指向 pathofexile.tw 的 OAuth 授權，使用編年史自己的客戶端，範圍含 account:characters。未登入探測在授權頁收到 HTTP 403，尚需玩家在正常瀏覽器驗證自己的角色匯出。不要複製瀏覽器 Cookie、借用編年史的客戶端或持有玩家密碼。

## App 直接連台服帳號

- [GGG 國際服 API 參考](https://www.pathofexile.com/developer/docs/reference#characters)的 List / Get Character 需要 account:characters；realm 中沒有台服，也未公布台服 API 主機於該頁。
- 認證碼流程、PKCE、應用程式註冊與 scope 以[官方 OAuth 指引](https://www.pathofexile.com/developer/docs/authorization)為準。台服官方開發者文件網址未能取得；編年史按鈕能證明第三方授權入口存在，無法證明本 App 已可註冊或直接打 API。
- 直接匯入要等台服營運方提供自己的 OAuth client、redirect URI、API 主機、資料使用條款和保護方式。之後以最小 scope 授權、開系統瀏覽器，先驗證角色清單和單一角色，再將資料轉 PoB。對照台服詞綴與 PoB 英文鍵，遇到無法映射的裝備須標記原文並保留資料。
- 先交付手動分享碼路徑。第三方的公用角色清單、舊角色網頁或 poe.ninja 機體不作為 App 的背景資料來源。
