# Android PoB 3.30 繁中語言包 v0.1

2026-11-27（台灣）。[第 0 階段盤點](https://github.com/asd8534140/exile-reader/blob/93be46e0b1e4ea81482b9f2cd47645583d18861c/research/pob-330-zh-hant/README.md)已保存。Hub 的 [r40 實機紀錄](https://github.com/asd8534140/exile-reader/issues/32#issuecomment-7209499761)確認圖片版天賦樹、配點與提示框已成功顯示，正式製作已開始。App 從背景回來與剪貼簿驗收由小克追蹤。[r43 開發紀錄](https://github.com/asd8534140/exile-reader/issues/32#issuecomment-7209727734)

## 首批交付

| 資料 | 範圍 |
| --- | --- |
| [ui.json](assets/poe1/zh-Hant-TW/ui.json) | 155 個精確顯示鍵。涵蓋頂欄與配置清單、主頁籤、常用選項、匯入／匯出和分享、天賦樹工具、技能、裝備、備註、比較控制項。 |
| [calculations.json](assets/poe1/zh-Hant-TW/calculations.json) | 68 個側欄計算標籤。涵蓋傷害、消耗、生命、護甲、閃避、抗性及承傷等。依 `Build.lua` 實際繪製欄位附加的冒號匹配。數值由 PoB 照原流程繪製。 |
| [glyphs.txt](glyphs.txt) | 所有輸出譯文的 Unicode 字元，單行排序去重，可用於裁切 Noto Sans TC。 |
| [review.tsv](review.tsv) | 232 條出處。保留英文、繁中、鎖定版上游檔案／行、Lua 字面值、控制項名稱或原始計算欄位 ID。空白的 ID 以檔案及行定位。 |
| [unmatched.tsv](unmatched.tsv) | 已辨識的待確認項，包含動態版本號、具名配置、比較數值、多行提示及配置條件內容。之後可合併 Android 實機缺詞紀錄。 |

兩個 UTF-8 JSON 共 10,454 位元組。PoE1 v3.30、PoB Community v2.69.0（`5606cc64fa9f15694e69001a52b90aa968d01a86`），語言 `zh-Hant-TW`，`packVersion: 1`。[上游版本](https://github.com/PathOfBuildingCommunity/PathOfBuilding/releases/tag/v2.69.0)

## 載入約定

採小克在 [Hub #32](https://github.com/asd8534140/exile-reader/issues/32#issuecomment-7209321743)提出的每類 JSON，使用 `meta`、`exact` 和 `patterns`。字典路徑是交付目錄，最終 APK 路徑由 Android 載入端決定。查無對應時顯示英文。整句精確匹配區分大小寫與空白。`^7`、`^xRRGGBB` 等前綴由繪製端分離與復原，字典鍵使用其後的文字。使用者可編輯的文字、貼上的分享碼、Notes 與自訂配置名稱保留原字，包括其文字剛好與介面標籤相同的情況。由於通用繪製掛鉤同時處理輸入欄，需在可識別的編輯上下文直接繞過查表。

本批 `patterns` 為空，可先用精確匹配驗收。動態文字需要在格式與游標位置確認後加入。多值模板建議使用帶索引捕捉並保留數字原字面。以同一機體驗證切換前後的計算結果與匯出資料，並在手機確認字型、換行、編輯欄游標和觸控位置。目前已有離線來源核對，Android 載入與計算一致性仍待小克實測。

## 來源與重用

- 英文取自鎖定版 PoB 的操作介面及原生計算欄位定義，附 [MIT 授權節錄](UPSTREAM-LICENSE.txt)。每筆翻譯由本批針對 PoB 顯示含義撰寫，PoB 專用詞採可辨識的功能描述，例如 Node Power 使用「天賦節點效益」。
- [PobTools-zh 格式](https://github.com/Hsiung-Shao/PobTools-zh/blob/40e0525b4f2ac52410c5d557a6f6fbca881b3aa6/docs/TRANSLATING.en.md)已用來核對整句匹配、色碼和編號佔位符策略。其 [LICENSE](https://github.com/Hsiung-Shao/PobTools-zh/blob/40e0525b4f2ac52410c5d557a6f6fbca881b3aa6/LICENSE)明列隨附繁中資料排除於原創程式碼的 MIT 授權。本批採來源錨點與重複標籤自動展開，未匯入其字典。
- 既有台服常用機制名稱可對照[流亡編年史機制條目](https://poedb.tw/tw/Game_mechanics)與[法術壓抑](https://poedb.tw/tw/Spell_suppression)。職業、昇華、天賦、技能寶石和物品實體的名稱與效果，下一批起依原始 ID 對照台服名稱。純淨腦既有雙服快照和編年史可作比對來源，遊戲資料量產與發布前逐來源核對權利。

## 離線重建

```sh
python3 build_pack.py /path/to/pinned-pob
python3 build_pack.py /path/to/pinned-pob --check
```

腳本逐筆核對鎖定版 Lua 字面值和計算欄位 ID，檢查完整匹配鍵衝突、格式佔位符、字元清單與資源預算。先完成計算頁與配置條件的其餘可查證標籤，再依序製作天賦樹、技能與輔助寶石、裝備與詞綴。
