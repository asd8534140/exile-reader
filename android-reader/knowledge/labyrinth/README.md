# 帝王迷宮橫向圖

入口為編年史的帝王迷宮。Android 原生 Canvas 支援四種難度、左右與上下拖曳、雙指或按鈕縮放、回到入口、點節點看詳細標記。實測或獲准使用的來源所附推薦順序以金色箭頭顯示。普通箭頭、鑰匙、門、Boss、神殿均有獨立標記。來源沒有推薦時會明示，App 不推測最佳路線。

## 來源現況

- [GGG 開發文件](https://www.pathofexile.com/developer/docs) 的公開 API 清單未列每日迷宮路線。
- [PoELab](https://www.poelab.com/) 提供每日地圖，人員維護。環境回傳 403。 [LabCompass](https://github.com/yznpku/LabCompass) 的 GPL-3.0 授權屬其原始碼；下載筆記另由 PoELab 提供。目前未證明 App 可自動抓取、再發佈或改畫路線，因此本版不內接。
- [PathOfLab](https://pathoflab.com/) 提供社群製作、投票及檢視，沒有找到公開授權的 App 取數介面。保留手動查看連結，沒有下載程式。
- [PoE Wiki](https://www.poewiki.net/wiki/The_Lord%27s_Labyrinth) 記載每日 00:00 UTC 重置，台灣時間 08:00。頁面只顯示日期和難度相符的匯入檔；重置後舊路線不會被標成今日。

## 匯入格式

匯入自己記錄或已獲授權的 JSON。根物件包含 `format=1`、`tier`（`normal`、`cruel`、`merciless`、`eternal`）、`utcDate`（當日 UTC 日期）、`source`（`kind=survey` 或 `authorized`、`credit`；獲授權時填 `permission`）、`rooms`、`passages`。房間各有 `id`、`name`、`column`、`row`、`marks`。有且只有一個 `START` 和一個 `FINISH`。標記可含 `GOLD_KEY`、`SILVER_KEY`、`GOLD_DOOR`、`SILVER_DOOR`、`BOSS`、`SHRINE`、`ROOM`。通路以 `[起點ID,終點ID]` 代表單向箭頭；`recommended` 為選填的入口到終點 ID 序列，每一步必須存在於通路。

來源標示來自檔案本身；App 檢查日期、結構及所填來源欄位，無法替使用者鑑定實測內容與授權真偽。出廠沒有任何預填路線，也沒有合法自動日更來源。測試中的抽象結構不打包為資料。

Android API 編譯及 JVM 日界、難度、房間、多標記、推薦路線與來源格式測試通過。滑動、縮放及實際路線匯入待手機驗收。
