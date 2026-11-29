# PTT 問答增量 · 2026.11.26.2

研讀四個真實玩家問題，先整理答案，再拆成用途、裝備部位、詞綴、製作操作、物等與角色問題。來源另包括確認台服俗稱用法的公開討論。歷史案例只用於判讀語意；過往成本、機率及失效配方未移植到 3.30。

## 已驗證更新

- 新增 12 筆資料，含 5 個傳奇別名、2 個顯性詞綴、4 個用途與一個多義別名。另補 5 筆可查詢的製裝及流派筆記。
- 核對雙服所有新正式名稱、基底與交易詞綴 ID。首版各表的資料全部保留，含 957 筆舊 GPT 知識。原始 SQLite 不變。
- 「鳳凰盾」可辨識為烈炎之翼／厚裝鳶盾；「史瓦林盾」、「蟲水」和「牛頭甲」也可使用。與 3.30 的普通、穢生與殘存規格區分。裝備俗稱不會推定數值或變體。
- ZIP 採既有格式 2，主機通過匯入、拒絕損壞檔與還原上一版測試。Android 實測及整句接入共用解析核心仍待完成。公式與問答參考資料均未改動 App。

| 產物 | 位元組 | SHA-256 |
| --- | ---: | --- |
| GPT-Pure-POE1-330-20261126-r2.zip | 3,490,495 | 567aaed1b513f5eaf64db3b876c458c414951d045d122357c8d773a56dae449a |
| catalog.sqlite | 19,095,552 | 306079bd478129f5e25d008d9757d5f3ef17ebf98b985705d232bc390a035e37 |

## 凍結與驗收

- 匯入版哈希先固定，再找仍未用於首版、本批或上一批論壇問答的討論串。八個新保留案例通過 3 個，5 個需確認，0 個過廣或錯誤查價草稿，0 次付費 AI。五個未過涉及兩筆毒蛛成品查詢、一筆獸園後綴判定、正火範圍取捨與內建多輔助頭盔。
- 首版 16 個案例在本版轉為回歸，先前通過的 10 個依舊全過。「鳳凰盾」的品項已能辨識，帶未辨識文字的整句案例仍保留失敗。它不計入本批新保留題。
- 累計 30 個已評分獨立案例。16 題首版整句、6 題人工拆欄位語意層、8 題第二版整句，分開計分。

## 重現

在知識庫目錄執行。先將首版 ZIP 解壓成一個只讀基準目錄，再複製本目錄上層的 `make_zip.py` 到該基準目錄。

```sh
PYTHONPATH=. python ptt-terms/extend.py /path/to/r1 /path/to/new-r2
python /path/to/new-r2/make_zip.py /path/to/GPT-Pure-POE1-330-20261126-r2.zip
python import_check.py /path/to/GPT-Pure-POE1-330-20261126-r2.zip
PYTHONPATH=. python ptt-terms/regression.py /path/to/baseline-directory /path/to/new-r2/catalog.sqlite
PYTHONPATH=. python ptt-terms/verify_holdout.py /path/to/new-r2 --original . --forum-holdout forum-qa/holdout.jsonl
```

執行回歸時，基準目錄需同時有原版 `catalog.sqlite` 及儲存庫的 `evidence/holdout.jsonl`。
