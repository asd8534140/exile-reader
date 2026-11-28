# 紫晶戒指詞綴基底研究

接手基準為 PR #39 的 r5（`57853275e66f09537bcaf843e0322f9ad59b075f`）。夜間研究仍有執行中紀錄，本批提交使用隔離分支 `work/gpt-pure-330-handoff`。檔案沿用 r5 凍結資料，Android 程式及交易核心維持在原基準。

| 詞綴 | 本批驗證結果 |
| --- | --- |
| T1 自然最大生命 | 紫晶戒指自然前綴，物等 44 起，100–114。來源池權重 1,000。共保存 T1–T8。 |
| 工藝台最小耐力球 | 後綴，+1。使用兩服皆存在的 `crafted.stat_3706959521`。 |
| 隱匿最小耐力球 | 後綴，同條詞綴有 +1 最小耐力球和 3–4% 擊殺時取得耐力球。兩個官方 ID 是反查候選，仍需確認交易站能否驗證同來源。 |

生命階級從鎖定池先依編年史的基底標籤檢查自然生成資格，再按物等及數值排名。明示 `ring: 0` 的規則優先於預設權重。自然生成、搜尋既有 T1 裝備和搜尋總生命各有語意。T1 交易條件仍需確認，因同一官方 Stat ID 可對應多個階級或來源。

最小耐力球的工藝台與隱匿後綴共用 `MinimumEnduranceCharges` 群。已鎖定的普通池中，同名的勢力詞綴只對特定盾牌標籤有權重。多詞綴句子的來源仍可保留為未決，避免把來源機械式綁到錯的詞綴。編年史不同頁面對工藝費用及解鎖地點的顯示有差異，本批資料省略這兩項。

依據見 [research.json](research.json)。[編年史紫晶戒指](https://poedb.tw/tw/Amethyst_Ring) · [編年史詞綴](https://poedb.tw/tw/Modifiers_list) · [PoE Wiki 戒指詞綴](https://www.poewiki.net/wiki/List_of_modifiers_for_rings) · [編年史耐力球](https://poedb.tw/tw/Endurance_charge)

## 重現與驗證

將既有 r5 格式 2 ZIP 解壓成 `r5/`。由專案根目錄執行。

```sh
kb=android-reader/knowledge/gpt-pure
python3 "$kb/affix-base/package.py" r5 handoff-verified
python3 handoff-verified/make_zip.py GPT-Pure-POE1-330-20261126-handoff.1.zip
python3 "$kb/affix-base/verify.py" handoff-verified/catalog.sqlite \
  GPT-Pure-POE1-330-20261126-r5.zip GPT-Pure-POE1-330-20261126-handoff.1.zip
```

13 組 r5 回歸與 8 組增量案例通過，另有雙向反查、壞包拒絕及真實兩版包回滾。逐表比對保留 r5 全部資料。160 次暖查詢 P95 為 0.98 ms，主機冷載入 87.84 ms。測量環境為主機 Python／SQLite，Android 及交易市場待驗證。完整輸出見 [evidence.json](evidence.json)。Android 全套檢查需要完整依賴，且包含已暫停的舊考試流程，僅執行本次變更相關的主機驗證。

包大小 5,759,932 bytes，SHA-256 `baebd1029cecb910fd9ae9d5a5e48052dcedb36a76dfc5fc08a981f8fcbac2a5`。本批範圍限紫晶戒指與上述詞綴；完整編年史覆蓋、實機速度及正式交易查詢仍待完成。
