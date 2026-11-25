# 開發者診斷中心 · Issue #8

`DiagnosticLog` 提供 App 私有的有界日誌、預覽、清除及手動 CSV 匯出。Android 事件與分享接線由 Claude 整合。

- 為 App 前景行程建立一個共用實例，傳入 `getNoBackupFilesDir().toPath()` 的私有子目錄。紀錄、讀檔、清除與匯出排到 I/O 執行緒。單一實例可接受多執行緒呼叫，PoB 子行程透過既有事件回到同一個擁有檔案的行程。
- 呼叫端把已知結果映射至 `Category`、`Status`、`Code`，計數與耗時由呼叫端計量。介面沒有任意文字欄位。不要改用其他日誌通道記下 OCR 原圖與文字、交易請求、帳號、API key 或 Throwable 訊息。
- 面板可顯示最近 128 則、手動清除與手動匯出。按匯出時使用 Android 檔案選擇器取得輸出串流，呼叫 `exportTo` 並關閉串流。清除只影響 App 私有副本，使用者自己保存的匯出檔由使用者管理。
- AI token 與費用屬後續事件；供應商 usage 或價表缺失時顯示未知。設定和 `SharedPreferences` 名稱維持現有值。
