# PoB 3.30 繁中遊戲資料轉換

[直接驗證或生成 v0.5 精確字典](DELIVERY-v0.5.md)

PoE1、PoB Community v2.69.0。這個資料夾保存轉換程式、分階段驗證紀錄與 SHA-256。原始及轉出的第三方遊戲字典留在依法取得的本機資料夾。可發布範圍須逐來源確認後才可把產物加入 APK 或 Git。PobTools-zh 的 MIT 授權限其原創程式碼，隨附繁中資料另列。台服正式用語可核對流亡編年史或既有純淨腦的正式市場快照。

- [PoB 來源 5606cc6](https://github.com/PathOfBuildingCommunity/PathOfBuilding/tree/5606cc64fa9f15694e69001a52b90aa968d01a86)
- [GGG 3.30 預覽樹 550fb34](https://github.com/grindinggear/skilltree-export/blob/550fb34ae7fca9ec4d760a2ac845bb2ba1032ec3/data.json)
- [PobTools-zh 參考字典 40e0525](https://github.com/Hsiung-Shao/PobTools-zh/tree/40e0525b4f2ac52410c5d557a6f6fbca881b3aa6/pob-zh-engine/dist/Data/poe1/zh-rTW)・[授權範圍](https://github.com/Hsiung-Shao/PobTools-zh/blob/40e0525b4f2ac52410c5d557a6f6fbca881b3aa6/LICENSE)
- [守林人（Raider 舊識別碼）](https://poedb.tw/tw/Warden)・[致命繁榮（42469）](https://poedb.tw/tw/Fatal_Flourish)

## 第 1 階段 v0.2

使用受信任的鎖定 PoB 資料與本機 Lua 執行器。預設 `texlua`，也可用 `--lua lua` 指定相容的 Lua CLI。轉換全程離線。

```sh
python3 build.py tree --pob /path/to/PoB --dictionary /path/to/zh-rTW \
  --official-tree /path/to/550fb34/data.json --output /path/to/local-output
```

`tree.by-id.json` 含完整圖譜的可具名節點、職業、主昇華及額外昇華的 ID 與英文。未配對列保留英文。GGG 3.30 預覽樹可複核 PoB 英文圖譜名稱與節點 ID 的關係。遇到同一英文競爭多個繁中譯名，`tree.json` 不啟用該精確鍵，以免跨節點誤譯。字元清單與衝突檔隨本機產物生成。天賦和專精的效果文字於第 4 階段以原始 ID 處理。

## 第 2 階段 v0.3

`--pure` 指向 handoff.15 ZIP 內解出的 `catalog.sqlite`。程式使用唯讀連線。

```sh
python3 build.py gems --pob /path/to/PoB --dictionary /path/to/zh-rTW \
  --pure /path/to/catalog.sqlite --output /path/to/local-output
```

以 PoB 資料鍵索引技能及輔助寶石，保存 `GrantedEffects.Id`、`variantId`、`gameId` 與顯示欄位。正式市場快照用同版本識別欄位複核，不把輻射版當普通火球。查證[引爆地雷](https://poedb.tw/tw/Detonate_Mines)與[風暴地雷](https://poedb.tw/tw/Stormblast_Mine)兩筆候選差異。

## 第 3 階段 v0.4

```sh
python3 build.py items --pob /path/to/PoB --dictionary /path/to/zh-rTW \
  --pure /path/to/catalog.sqlite --output /path/to/local-output
```

保留基底 `baseId`。傳奇資料依原始來源位置和基底定位，並以純淨腦雙服快照的類別、正式物品名及基底三欄交叉驗證。包含 PoB 的賽事與程式生成傳奇資料。無獨立傳奇 ID 的資料保留 PoB 檔案／序號與基底。原始基底異寫以核實過的 `Maelström Staff` 型號查找。[屍綻血玫](https://poedb.tw/tw/Corpse_Rose)由編年史補驗名稱與基底。

## 第 4 階段 v0.5

```sh
python3 build.py templates --pob /path/to/PoB --dictionary /path/to/zh-rTW \
  --pure /path/to/catalog.sqlite --output /path/to/local-output
python3 assemble.py --core ../assets/poe1/zh-Hant-TW \
  --generated /path/to/local-output --output /path/to/local-build
```

裝備詞綴由 PoB 的原始遊戲屬性 ID 向量和數值限制找對照。交易詞綴另用純淨腦雙服相同官方 Stat ID，只接受各語言唯一且零或一個匿名佔位符的條件。天賦和專精的固定效果使用完整字面行或可唯一填值的模板。未證實的條件保留英文。節點 ID、專精效果 ID 與遊戲屬性 ID 留在對照表。

`templates.pending-format.json` 留在轉換輸出，供小克釐清多值編號、正負號、括號範圍、數字本地化及多行文字規則。上線字典的 `patterns` 仍為空。輸入欄和 Notes 需要繞開顯示翻譯，寬度和游標測試由小克負責。

組裝器合併已確認的精確字典、統一字元清單，以及各字典之間的同名衝突。舊版 UI／計算鍵優先，其餘互相衝突的遊戲名保留於核對報告。只有 `runtime/` 供載入端讀取，其他生成檔是診斷資料。產出包仍依來源權利處理。
