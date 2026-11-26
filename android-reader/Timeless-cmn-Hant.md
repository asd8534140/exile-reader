# 永恆珠寶繁中效果資料

`assets/timeless/effects-330-cmn-Hant.json` 涵蓋舊版六種珠寶在 `index-330.json` 可映射的 278 個 PoB 全域效果 ID。包含六種珠寶名、現行可選歷史人物、天賦名及效果文字。英勇的悲劇三個人名沿用本季台服編年史顯示的英文。未找到官方天賦名的列，用已本地化的首條效果當作搜尋與顯示標籤，英文名及鍵仍可讀。靈魂／深淵系列的資料格式留在其他功能線。

- `TimelessLocale.load` 可開啟資產；`effect` 接 `TimelessLut.inspect` 或 `TimelessLut.find` 的全域效果 ID，`search` 可由繁中或英文取得候選 ID。若所選詞同時對應追加與替換，需保留可選項並依珠寶種類預篩。
- `Glorious Vanity` 的可變列包含實際 roll，前段才是 ID。長度 2／3 時只查第一個 ID，長度 6／8 時只查前半。文字是版本化的範圍描述，顯示實際 roll 仍須依 PoB stats 格式解碼。其餘固定列是一個 ID。關鍵天賦由歷史人物決定，不能只用種子猜人名。
- 英勇的悲劇部分繁中網頁顯示的條件和 PoB 3.30 英文資料相反，例如護體保護。此處跟隨固定版 PoB 的未破損條件及該頁英文資料，保留差異供台服遊戲實測。
- 資料由 [PoB Community 固定版 LegionPassives](https://github.com/PathOfBuildingCommunity/PathOfBuilding/blob/5606cc64fa9f15694e69001a52b90aa968d01a86/src/Data/TimelessJewelData/LegionPassives.lua) 的結構、[ExileAppraiser v0.3.13](https://github.com/Hsiung-Shao/exile-appraiser/tree/v0.3.13/data/poe1/cmn-Hant) 繁中詞綴語彙、獨立翻譯及 [PoEDB 台服名稱](https://poedb.tw/tw/Timeless_Jewel) 編成。既有 PoB MIT 聲明在 assets/timeless 下。
- 重建用 `python android-reader/tools/build-timeless-zh.py <index-330.json> <pinned LegionPassives.lua> <cmn-Hant stats.ndjson> <output>`。缺譯的實際效果會讓生成失敗。

本輪資料與本機查詢模組已接上 ID 契約。珠寶畫面接線時以該模組取顯示值，再用現有 `TimelessLut` 進行 seed 正反查。
