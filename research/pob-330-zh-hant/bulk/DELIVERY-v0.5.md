# PoB 繁中 v0.5 精確字典交付

PoE1 3.30，PoB Community 2.69.0（`5606cc64fa9f15694e69001a52b90aa968d01a86`）。既有 v0.2～v0.5 產物已找回。六份 runtime JSON 與字元清單均核對原 [assembly.report.json](assembly.report.json)，完整大小及 SHA-256 見 [delivery-v0.5.json](delivery-v0.5.json)。六份 JSON 共 989,165 bytes、13,573 個獨立精確鍵。字元清單另計 6,719 bytes。

## 取用

從 `work/pob-330-zh-hant` 檢出本交付，不需要合併開發分支。需 Python 3.10+ 和相容的 Lua CLI（預設 `texlua`，可用 `--lua lua` 指定）。在 `research/pob-330-zh-hant/` 執行。以下輸出路徑採 POSIX shell 範例，Windows 可改成自己的路徑，命令可寫成一行。

**已有 v0.5 產物**時直接驗證，使用原檔。

```sh
python3 bulk/deliver.py verify /path/to/existing/assembly
```

**尚無產物**時，準備從使用者帳號取得的 [handoff.15 ZIP](https://chatgpt.com/library?file_id=libfile_55b6dc36abf881918dd1a5c5e4484c87&account_id=personal)。檔名 `GPT-Pure-POE1-330-20261127-handoff.15.zip`，6,377,877 bytes，SHA-256 `ba2697947c0fd9a0bd467ccd8e503f6ef82aaad6677280b555de78842d76f300`。已有相同版本解出的 SQLite 可改用 `--pure-db /path/to/catalog.sqlite`，工具會核對資料庫雜湊。GitHub 私人儲存庫的權限不等於能開啟使用者帳號中的 ZIP。

```sh
python3 bulk/deliver.py generate /path/to/local/pob-v05 \
  --cache /path/to/local/pob-v05-inputs \
  --pure-zip /path/to/GPT-Pure-POE1-330-20261127-handoff.15.zip \
  --fetch-public
```

`--fetch-public` 只取階段報告列出的固定 GitHub 版本檔案，先驗 SHA-256 再使用。已持有合法取得的來源時，可省略 `--fetch-public` 全程離線，依 [tree.report.json](tree.report.json)、[gems.report.json](gems.report.json)、[items.report.json](items.report.json)、[templates.report.json](templates.report.json) 的相對路徑將 `pob/`、`ggg/`、`dict/`放入快取目錄，SQLite 仍透過參數傳入。工具會核對四階段輸出與最終組裝雜湊。若最終輸出路徑已存在，會檢查原檔而保留原目錄。產物路徑為：

- `/path/to/local/pob-v05/runtime/`，包含 `ui.json`、`calculations.json`、`tree.json`、`gems.json`、`items.json`、`templates.json`。
- `/path/to/local/pob-v05/glyphs.txt`，完整字元清單。

## 來源條件

| 來源 | 這次交付的使用界線 |
| --- | --- |
| [PoB Community 2.69.0 授權](https://github.com/PathOfBuildingCommunity/PathOfBuilding/blob/v2.69.0/LICENSE.md) | PoB 程式碼主要為 MIT，第三方元件及帶 GGG 聲明的遊戲資料分別處理。v0.1 的 UI、計算譯文在分支已有原始交付，附 PoB 授權節錄。 |
| [PobTools-zh LICENSE](https://github.com/Hsiung-Shao/PobTools-zh/blob/40e0525b4f2ac52410c5d557a6f6fbca881b3aa6/LICENSE)・[NOTICE](https://github.com/Hsiung-Shao/PobTools-zh/blob/40e0525b4f2ac52410c5d557a6f6fbca881b3aa6/NOTICE.md) | MIT 涵蓋專案原創程式。遊戲衍生繁中字典明列不在 MIT 範圍。NOTICE 說明粉絲工具用途及出處要求，未找到 GGG 授予本 App 再散布完整字典的明文。 |
| [GGG 資料匯出](https://www.pathofexile.com/developer/docs/data)・[使用條款](https://www.pathofexile.com/legal/terms-of-use-and-privacy-policy)・[台服條款](https://pathofexile.tw/legal/terms-of-use-and-privacy-policy) | 公開匯出用於圖譜 ID 與版本核對。未查得完整資料可由本 App 轉交或隨 APK 散布的授權。純淨腦 handoff.15 的 NOTICE 也保留交易快照及遊戲資料的原權利。 |
| [流亡編年史](https://poedb.tw/tw/Developer_API) | 少量名稱交叉驗證。頁尾對 Wiki 內容標示 CC BY-NC-SA 3.0，另有標示者從其標示。該授權不能推及所引用的 GGG 遊戲資料。 |

本交付支援持有合法來源的人，在自己的本機做個人、非商業測試。私人 Git 或只把 APK 給一人，仍涉及將完整遊戲衍生字典移交他人。本次已確認的來源不足以批准該移交，所以分支交付可執行工具、出處與雜湊，完整遊戲字典由持有來源者在本機產生。現有 UI／計算資源照原路徑可讀。

## Android 接線

- 在已確認有權使用的本機測試建置，把生成的六份 `runtime/*.json` 作為 `android-reader/pob-bench/lang/zh-Hant-TW/` 的字典輸入，並使用同批 `glyphs.txt` 裁字型。本機測試 assets 不納入發布產物或遠端版本。
- 六份使用 `meta`、`exact`、`patterns: []`。不要把舊 UI／計算副本與組裝後的同名 JSON 同時載入。英文字串回退、色碼回填及 EditControl 的不翻譯標記沿用 r55。
- 18,500 個動態格式候選沒有放入整合目錄。以同一機體比對中英切換後計算欄位和匯出內容，並檢查天賦、技能、裝備、字型與輸入框。本次核對為主機重建與檔案驗證。
