# Teach-room 詞綴資料

兩份 gzip 檔原樣複製自 `26a95cfe0a271a32f9e36d455d3a0c30f52560f0` 的 `android-reader/assets/itemdb/`。`catalog.py` 在建置時驗證 SHA-256，並內嵌可直接比對的單數值正式詞綴及權重至少 80、只對應單一詞綴 ID 的查詢別名。同一別名若對應多個達門檻的 ID，解析時會要求澄清。建置與查詢只讀本地檔案。

裸寫「全抗」沿用 Android 搜尋的三元素抗性合計規則。「顯性全元素抗性」指單條顯性詞綴。「三抗」仍會確認玩家要的是合計還是每種元素個別下限。固定魔符效果透過正式基底類型表達。

免費 Worker 保持 `STUDIO_ENABLE_R8=false`，建置時採用 r8 已審核的詞綴名稱。完整 r8 服務可選配。

`ring-charge-sources.json` 由同一專案的 `android-reader/assets/itemdb/unique-fingerprints.tsv` 與英文 `items.ndjson` 交叉產生，記錄已核對的傳奇戒指及其原生最大充能球顯性詞綴。通用充能球術語沿用正式 3.30 交易資料的 ID。命名戒指可依資料選用瓦爾隱性版本，保留岡姆戒指等裝備的原生顯性最大耐力球。

`item-names.json.gz` 以既有雙語 `android-reader/assets/appraiser/data/poe1/*/items.ndjson`、`gem-catalog.tsv` 和 `aliases.tsv` 匯出 4,658 筆名錄，包含 826 筆寶石。星團珠寶使用 `cluster-enchants.tsv`、`cluster-notables.tsv` 與現有詞綴庫的文字，核對 3.30 官方交易詞綴及選項 ID 後收錄至 `cluster-trade.json`。建置只讀本地檔案。

`watchers-eye-ids.json` 記錄看守之眼的 87 個專屬 ID，依編年史的看守之眼詞綴清單核對歸屬。建置時從本地詞綴庫自動取出中英文名稱。 [看守之眼詞綴清單](https://poedb.tw/us/Watchers_Eye#WatchersEyeModifiers)

`implicit-trade.json` 補上本地 TSV 省略的 `implicit` 命名空間。ID 與中文名稱重用 3.30 官方交易快照，英文名稱與類型取自專案的 `stats.ndjson` 及既有詞綴庫。交易 JSON 保留 `corrupted: true` 條件。
