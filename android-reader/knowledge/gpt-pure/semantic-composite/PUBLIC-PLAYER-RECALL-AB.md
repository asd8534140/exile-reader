# 現成召回函式與公開原句 A/B

資料 handoff.15，基準程式 `c88c0b3e63d54207e9d60444e3d24e716757a60e`。直接移植 [poe-market-zh page/stat-search.js](https://github.com/Hsiung-Shao/poe-market-zh/blob/65ca56977b713c17b6129b51c12d685ea217f57f/page/stat-search.js) 的 MIT 前進／後退子序列評分、token AND 及短查詢門檻。保留 LICENSE。Python 增加字元倒排候選交集及 top-k 上限以減少全表掃描。以 `--market-recall` 啟用，僅補 STAT 候選，精確 n-gram 命中優先，不影響切分、相似分數之外的求值或輸出交易條件。未跨評分尺度計算分差。

凍結 8 則公開原句／原句片段、13 個可定位語意片段。來源、逐字輸入與人工標註在 `public-player-recall-holdout-20261127.json`，與上一輪工程探針分離。本批同一研究者收集及標註，樣本集中於鞋速等屬性，未取得第三方標註或可以外推的代表性。

| 指標 | 舊 n-gram | 實驗候選 |
| --- | ---: | ---: |
| top-5 已標註片段召回 | 10/13 | 11/13 |
| 完整離線搜尋 | 0/2 | 0/2 |
| 正確拒答 | 6/6 | 6/6 |
| 錯配交易計畫 | 0/8 | 0/8 |
| 候選主機 p50／p95 | 18.604／372.530 ms | 23.530／232.870 ms |
| 端到端主機 p50／p95 | 242.438／520.679 ms | 229.939／498.305 ms |

補回「移速」。仍會漏掉「30%跑」與「%ms」。完整正例卡在語句切分／條件綁定，候選排名不能驗證比較符號、否定或取代交易編譯。延遲為同程序每案三次、獨立兩擇順序固定的暖機量測，需用更大樣本及交錯重測確認。Android 與即時掛單未執行。原型維持實驗開關，尚未提升完整搜尋率。

執行 `verify_public_player_recall.py <catalog.sqlite>` 重現。`public-player-recall-ab-evidence.json` 保存原句集 SHA 和逐例結果。
