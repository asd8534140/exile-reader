# 候選召回技術評估與驗證基線

依 [PR #40 最新技術評估](https://github.com/asd8534140/exile-reader/pull/40#issuecomment-7220245209) 先核對既有架構。診斷使用 handoff.15 與 `c9c730c74b97286dff0626fe87d258c52e3e4bdd`。catalog SHA-256 `1c10ff6439fa655edc476aa68f75b7e4be00123cc0dc0ad23520658220417eda`。

- `semantic_plan.py` 已保留原文位置，優先使用最長別名，再做切分、型別判斷與交易核對。`KnowledgeIndex.recall` 已可依目標服回傳 2–3 gram 候選、來源及 `recall_only`，可用相同介面比較有界編輯距離或 embedding。
- 現有詞綴概念、資料來源及正式 ID 可供 `StatBinding` 沿用。跨服正式綁定仍需明示單位、基底和詞綴來源，並保留官方支援與生成證據。`semantic-plan.schema.json` 的結構驗證需與 Python 的欄位、數值、角色檢查共同使用。
- 11 個研究端診斷字串證據見 `semantic-recall-assessment-evidence.json`。混抗 23%／67% 的召回候選和分數相同。「不要混抗」仍召回正向總混抗，單字「抗」無 2–3 gram。「物品等級至少79」若交給 STAT 召回會出現詞綴候選，正式搜尋已由 PANEL 處理。單次主機召回「lightning resistance」約 266 ms、「life regeneration」約 421 ms。這些是開發診斷，未標註盲測正解，未量得 p95 或 Android 效能。

## 後續比較基準

1. 收集外部玩家實際失敗的未改寫原句，凍結內容、標註規格與 SHA-256，並按語意模板及裝備群隔離開發集與盲測集。標記跨度、型別、比較、正負、單位、作用域、來源及官方條件。保留單字、省略、近義錯配、否定、錯裝備及語意確實有歧義的負例。
2. 對相同原句和候選數比較現有最長別名／n-gram、有界編輯距離、可選 embedding。分別計算正確詞界與 recall@k、top-1 錯配、條件 F1、完整搜尋率及正確拒答率。候選只能參與召回。正式 ID 綁定需通過目標服、效果、來源、基底與數值驗證。
3. 字元基準仍有足夠漏召回時，再用固定詞段和既有實體比較本機模型。發布方列出 384 維向量及約 118 MB 的 ARM64 qint8 權重。Tokenizer、runtime、向量資料及索引另計。先核對 operator 支援，再在目標 Android 量冷啟與暖機 p50/p95、尖峰 RAM 與增量包大小。PoE 繁中黑話召回與手機效能皆待實測。 [模型卡](https://huggingface.co/sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2) · [ARM64 權重](https://huggingface.co/sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2/tree/main/onnx) · [行動裝置相容性](https://onnxruntime.ai/docs/tutorials/mobile/helpers/model-usability-checker.html)

本批只保存技術評估及證據。未下載模型、修改解析器或發出交易查詢。
