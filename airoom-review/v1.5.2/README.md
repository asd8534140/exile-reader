# AIROOM v1.5.2 智慧搜尋修補

以正式 v1.5.1 `3c3fa1c9` 組裝，沿用原聊天室模組、D1 結構、知識、價目表與預算。候選尚未切換正式流量。

輸入「250%以上的箭袋弓」時，本機先保留鰥寡之托、粗製弓、數值 250% 與下限方向。AI 只研究未解的效果，回覆從既有資料找到的候選。系統驗證後才會用 `explicit.stat_1200678966` 編譯台服官方交易搜尋，並保存物品範圍內的百分比用法。日後可直接支援不同數值、區間、預算與國際服名稱。

若 AI 仍無法確認，工作室會顯示具體問題和可用選項。選擇或輸入簡短回答會接續原任務，保留原始需求、已核對的詞綴和預算。多個未解片段會接續提問。真正歧義的解答不會被當成同件物品的永久預設詞義。

本版取用現有工作室 D1 規則與鎖定的 handoff.15，含 1,107 件可對應交易詞綴的物品資料與 2,904 個候選關係。完整 r8 Python 執行器仍在原環境。新增的候選關係引用雙服身分、官方詞綴快照及既存物品數值資料，鰥寡之托的 150%–250% 基礎範圍另由 POE1 編年史核對。https://poedb.tw/tw/Widowhail

## 驗收

`AIROOM-v1.5.2-offline.html` 可離線打開，內含本機解析器與已核對資料。研究階段由下列測試使用模擬 Claude、GPT 與 SQLite 驗證。真實驗收費用為 US$0。完整測試輸出存於 `OFFLINE-TESTS.txt`。

```sh
AIROOM_BUILD="$PWD/candidate" \
AIROOM_PREVIOUS_BUILD="$PWD/fixtures/archived-v1.5" \
node --test source/tests/*.test.*
```

## 未來 GPT 接入

只有在設定 `AIROOM_V15_GPT=1`、`OPENAI_API_KEY`、`OPENAI_MODEL`，且既有帳本有已核實的價格時，GPT 才能使用。Claude 已解決或已確認真正歧義時不呼叫第二位。Claude 無法確認時，GPT 取得同一份已知條件與候選做一次複核。兩次呼叫各自經過原預算核對。正式環境此次沒有變更。

## 原始碼與資料

`candidate/` 含準備好的雙模組 Worker，現有正式 D1 已有本版使用的結構。使用 `source/worker/build-v15.py` 的 `--production-base` 參數可從核對過的正式模組重新組裝，腳本會驗證正式模組雜湊。 `source/worker/export-research-evidence.py` 只讀取已鎖定的 handoff.15 SQLite，供重現物品與詞綴候選索引。
