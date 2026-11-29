# 桌面離線交易預覽基準

解析器鎖定 `33623e4c8ed315424e731c0fba05ed863bc7e09f`，搭配 handoff.15 SQLite `1c10ff6439fa655edc476aa68f75b7e4be00123cc0dc0ad23520658220417eda`。Linux x86_64、Python 3.12.14。測量含語意解析、SQLite 查詢、交易預覽與 JSON 編碼。初始化一欄為在已載入模組的同一程序新建 Matcher，未清除 OS 檔案快取。每服三個新複合輸入，各輪轉 60 次，包含完整條件與按預期保留的案例。

| 語系 | 初始化 | 首次預覽 | 重複預覽中位數 | 重複預覽 p95 |
|---|---:|---:|---:|---:|
| 台服繁中 | 175.565 ms | 14.384 ms | 10.091 ms | 14.425 ms |
| 國際服英語 | 134.222 ms | 7.514 ms | 7.099 ms | 10.147 ms |

可用 `python3 -B benchmark_trade_preview.py /path/to/catalog.sqlite --revision 33623e4c8ed315424e731c0fba05ed863bc7e09f` 重跑。資料包沿用 handoff.15。未量 Android 程序啟動、匯入、OCR、UI 或聯網，仍需 Android 裝置獨立驗證一秒目標。接續可核對明確可表達的其他裝備／傳奇狀態，以及安排原型獨立 Android 測試點。
