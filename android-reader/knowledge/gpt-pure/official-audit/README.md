# 官方快照完整性 · r3

鎖定首版的台服及國際服官方交易 JSON。依品項類別、正式名、基底、版本和詞綴 ID 逐筆比對，不依靠模糊名稱比對。

| 區域 | 全品項 | 傳奇 | 普通基底 | 詞綴 ID | 官方詞綴用語 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 台服 | 6499/6499 | 1568/1568 | 1120/1120 | 17973/17973 | 18195/18195 |
| 國際服 | 6256/6256 | 1570/1570 | 1128/1128 | 18454/18454 | 18674/18674 |

首版與 r2 有 442 筆同 ID 的替代文字未保存。r3 的 `stat_wordings` 將它們一併保存，保留現有 `stats` 表、原本資料列與 957 筆原始 GPT 術語。這是官方快照涵蓋率。它不表示遊戲中所有詞綴皆可搜尋，也不等於簡中全物品、全部非交易詞、所有隱詞及製裝池覆蓋。自然階級資料 25,295 筆、詞綴池 15,001 筆，需繼續核對不同版本與來源。

本批另外驗證 5 件正式物品的機制與關聯、4 件簡中名稱、7 個啟用名稱或縮寫、4 個保留候選及 5 條主題查詢。已核對嗓音與魔血雙服的實際交易詞綴 ID。結構化參數的草稿通過 7 個檢查；凍結後的原句保留測試是 1/3，仍缺「1 廢」數字組合及咒死流派診斷。上輪合計 30 題，本輪增加至 33 個已評分保留題，分開統計。

## 更新檔

`GPT-Pure-POE1-330-20261126-r3.zip` 4,949,259 bytes，SHA-256 `0b6d2ef24002f438d5f99fe72b39c02e239c0b94b61adf9428c6b9a9d8477aca`。  
SQLite 25,923,584 bytes，SHA-256 `5a436e7974cc9d3e6f22f8b53afeaf830a561b50a6e49eafd0921b79389eb2ba`。

匯入資料格式維持 2。主機通過真實 ZIP 讀取、破損資料拒絕與還原；App 實機未驗證。

重現時從已驗證 r2 ZIP 解壓後，補入儲存庫既有 `make_zip.py`。持有原官方 JSON 須符合 lock 檔中的原始雜湊，再執行：

```sh
PYTHONPATH=. python official-audit/expand.py /path/to/r2 /path/to/official-snapshot /path/to/r3
python /path/to/r3/make_zip.py /path/to/r3.zip
python import_check.py /path/to/r3.zip
PYTHONPATH=. python official-audit/audit.py /path/to/r3/catalog.sqlite /path/to/r3/catalog.lock.json /path/to/official-snapshot
```

原句回歸 24 題保住 r2 已過的 13 題。「小獵首」在舊離線參考程式會暫列獵首，但保留未確認與空交易 JSON。共用核心需先處理較長的多義詞再比對其內的正式名稱；App 離線查名只列經核對的候選，不當作已辨識。
