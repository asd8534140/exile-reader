# 永恆珠寶本機索引

固定 PoB Community commit 5606cc64fa9f15694e69001a52b90aa968d01a86，適用同一版本的 3.30 節點資料。索引含節點順序、effect ID 對照及官方資料分片的 Git blob 雜湊，授權在同目錄。[PoB 上游](https://github.com/PathOfBuildingCommunity/PathOfBuilding/tree/5606cc64fa9f15694e69001a52b90aa968d01a86/src/Data/TimelessJewelData)

- 使用者選擇珠寶後，呼叫 `TimelessPacks.installOfficial`，分片驗證後以原子寫入保存單一珠寶的離線資料。查詢本身不用網路，重查同一珠寶用本地檔案。掃描只載入選定插槽的節點列。
- `TimelessLut.inspect` 回傳選定 seed 所命中的節點效果 ID；`find` 依同一插槽半徑內指定效果命中數排序。支援原版六種格式，未納入 3.30 深淵軍團珠寶的另一套資料。審核索引和讀值已用上游 Militant Faith 實際資料測試。
- Android 端以相同版本的 PoB 提供插槽內節點 ID、歷史人物的關鍵天賦、繁中效果及查價選項。初次下載場景、完整六種珠寶及實機記憶體需在接線後驗收。此模組的效果查表不會改動既有 PoB 傷害計算。
