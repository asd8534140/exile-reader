# 跨屬性合計的條件與候選

解析器版本為本紀錄所在提交，SQLite 與格式 2 包沿用 handoff.15。「力敏智合計／三項屬性總和／sum of the three attributes」可辨識單一整數門檻，保存原文、比較方向、點數與三個雙服單項總量的候選 ID 和正式用語。候選權重皆為一，表示加總語意。生命、腐化及需求等級等獨立條件仍可保留。矛盾比較或小數維持待確認。

鎖定快照提供各項總量的 `pseudo.pseudo_total_strength`、`pseudo.pseudo_total_dexterity`、`pseudo.pseudo_total_intelligence`，並有用語為「全能力」的另一欄。後者的編年史詞綴語意是對各項一起增加。原始 PoB 池的單項及全能力自然後綴證據另見 `TRADE-ATTRIBUTE-BASE-POOL.md`。現有證據未核對官方搜尋的加權 JSON 及缺屬性時的加總行為，所有跨屬性合計均維持非可執行候選。[官方開發者參考](https://www.pathofexile.com/developer/docs/reference) · [能力值](https://poedb.tw/us/Attributes)

5 組新例及 8 組既有逐項門檻回歸通過。未送市場查詢，Android 未實測。後續可取得目標服官方 UI 匯出或可追溯的測試記錄後再確認聚合欄位。
