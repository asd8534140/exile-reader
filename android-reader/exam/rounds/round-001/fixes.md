# round-001 訂正紀錄（核心 1.27.1 → 1.27.2）
GPT 最終成績 69/100（31 題錯；079／088／091 經使用者裁決給分）。基線 `answers.jsonl` 保留不動；訂正後答案 `answers-after-fix1.jsonl`。

| 類別 | 題目 | 修正（通則，不寫死題目） |
|---|---|---|
| 武器種類 | 010 020 030 040 050 060 070 | `TradeFinder.CATEGORIES` 新增 `weapon`（交易站「任何武器」）；只認獨立的「武器」（`WEAPON_ALONE`：前面不能是中文／英文字母，後面不能接傷害／攻擊等詞）；`weapon` 不進 kindWords，避免擋掉「近戰武器攻擊速度」這類詞庫別名 |
| 數值範圍 | 041–050 | `RANGE` 先抓「A到/至/~/-B」→ min＋max |
| 中文數字／球詞 | 073 076 093 | `chineseNumber`（七十、二十三、一百二十、兩百）；只收「緊接詞綴後」且（多字數或前有加／至少／最少）；`curated-aliases.tsv` 新增紅／綠／藍球 下限／上限 |
| 正火導購 | 083 084 085 086 087 | `BuildShopping.match`：有「正火」但沒有頭盔 → 不送一般搜尋，回說明＋choices（改用一般搜尋＝拿掉「正火」保留其他條件／查正火頭盔）；「不要腐化」→ 所有方案 `corrupted=false` |
| 錯字 | 094 095 | 既有 `suggestions()` 現在也輸出在答案（`suggestions`）；`send_allowed=false` |
| 矛盾 | 096 099 | `TradeFinder.conflict()`（要有又不要、下限>上限）；UI 不顯示搜尋鈕直到刪掉其中一個；「又低於50」併入同一詞綴第二界線 |
| OR | 097 | `Condition.orGroup` → 交易 JSON `{"type":"count","value":{"min":1}}` |
| 重複／籠統 | 098 100 | 重複數字 → 提問（附去重句）；「好用」等 → 提問，不搜尋 |

裁決備註：079、088、091 依使用者裁決給分，091 不推廣到所有語言（總混抗仍用 pseudo）。
未驗證：`weapon` 類別與 `count` 群組的台服／國際服接受度——見 trade-verify（國際服）；台服因 CI 憑證限制無法驗證。
