# 五層離線語意交接草案 0.1

原型入口是 `semantic_plan.py`。調用者保留原始語句、指定台服或國際服，並使用與解析器配對的格式 2 知識包。本草案是新增的研究介面。原本的查詢預覽、知識包與 App 入口繼續可直接使用。

## 知識實體

| 欄位 | 意義 |
| --- | --- |
| `id` | 官方 Stat ID、分類欄位值或本機命名空間鍵。僅目標服官方 Stat ID 可進該類交易欄位。 |
| `type` | `STAT`、`BASE`、`UNIQUE`、`SLOT` 或 `CURRENCY`。 |
| `names[]` | 文字、證據來源、召回用權重。舊詞表的別名也能參與召回，但不能自動成為交易條件。 |
| `slot[]`、`base` | 可關聯的槽位與已知物品基底。 |
| `statGroup` | 鎖定來源池唯一指向的詞綴群；有多個群組或缺證據時留空。它本身不證明可生成或互斥。 |
| `polarity`、`valueKind` | 適用的比較值口徑；未核對時留空。實際正負、比較、數字、單位另留在句中節點。 |
| `exclusiveWith[]`、`expandsTo[]` | 互斥及展開的實體 ID。目前未知互斥留空。展開是候選，使用者要各自門檻或合計得由句中語意決定。 |

## 搜尋計畫

- `schemaVersion` 為 `semantic-plan/0.1`。 `raw` 和 `realm` 為必要欄位。 `nodes[]` 保留原文與 Unicode 字元半開區間 `[start,end)`，App 採 UTF-16 時需換算。 `conditionGraph` 以節點索引區分物品範圍、條件、AND、可辨識的 OR、EACH 與 SUM。對未明示優先序的組合和自由否定保留待確認。
- `clarifications[]` 提供未覆蓋文字、候選、語意來源及排名差距。2–3 gram、正規化別名與型別加權用於召回。名次、分差和字元覆蓋都不能驗證搜尋。
- `candidateTrace[]` 記錄被選節點的原文區間、證據入口和階段。`coverage` 仍缺切分，`disambiguation` 仍缺語意範圍，`trade_compilation` 已辨識但未核對交易表示。 `isolated_legacy_clause` 只來自單一、完整消費的空詞綴語句，未重餵整句。 `PANEL` 的 `role=PROP` 是物品屬性欄，和詞綴 Stat ID 分開。
- `PANEL.field` 連到官方區段及欄位。`bounds` 只在核對目標服欄位和數值口徑後提供。可選的 `basis` 說明計算基準。`allWhite=true` 需要確切總插槽數才可編譯，白洞條件本身沒有數值上下限。欄位或數值未核對時提供 `panel_validation` 待確認及原文理由。
- `STAT.comparison=range` 時，`number` 和 `upper` 分別是同一條件的含端點下限與上限。交易預覽須保留兩個邊界。與同詞綴其他條件併用時取交集。
- `SLOT.category` 是目標服已核對的官方類別 ID。同 ID 的另一語言正式名稱可作輸入。如果另一語言的類別名同時命中基底，`categoryCandidate` 會留下待確認的類別候選，原型不會自動編譯。
- `GROUP` 可保留明示力敏智合計的比較值、組件候選及原文區間，條件圖會標示 `SUM`。群組內的官方候選分別代表各屬性總量；其加權組合留待確認。
- `PRICE` 有已明示的單一標價幣別及含端點門檻時，以 `option` 和 `bounds` 對應 `trade_filters.price`。跨幣別、未綁定預算、匯率等值與嚴格不含端點的比較仍待確認。
- 中文詞綴的數值後綴 `up` 表示含端點下限。單字「跑」限明示鞋子類別的數值詞綴，並可透過已核對俗稱反向查回雙服正式文字。
- `conditionGraph.connectiveNodeIndices` 回指運算詞的原文。只有 AND 確認可共用的裝備身分列在 `scopeNodeIndices`。OR 保留裝備在各側，兩側都各有明確身分時可標示 `scopeResolution=branch_local`，仍只供理解。範圍未定為 `ambiguous`，交接端需保留原文。
- `status=offline_preview` 才會有 `preview.trade_json`。原型只委託既有的離線編譯器，並核對其輸出保留所有已標註的 Stat ID 與比較值。知識／編年史搜尋可直接使用候選與生成證據。查價接收端仍需按既有交易服務契約驗證。 `needs_confirmation` 一律沒有可執行 JSON。
- `preview.generation_evidence`、`socket_generation_evidence` 與交易表示獨立。未知有效性、成交狀態、價格貨幣的數值綁定、賽季與台服即時掛單均不得自行推定。
- 目前只交接已核對的 AND 預覽。OR、至少 N 條、自由否定、來源未定、未綁定價格及未解析文本留原文。單一寬泛詞、沒有確認至少／合計的三抗、召喚物與玩家錯位、同形錯字或錯單位均不得靠模糊名次代填。

既有的雙服 snapshot、編年史機制和 PoB 池按照來源用途分別保留。規格先供小克檢視，未修改 App 查價核心或資料包格式。
