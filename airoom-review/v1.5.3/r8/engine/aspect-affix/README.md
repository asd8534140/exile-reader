# 獸園祝福詞綴與官方授予技能效果

接續 PR #39 最新已驗證 r6（`505f0f46f2c7efb3218c74feaccb90f64d066749`）。新增 8 筆來源對應，涵蓋傲貓、飛羽、毒蛛、蟹將 4 種正式祝福，各有 20、30 級後綴。4 個 `explicit.effect_*` 均有台服及國際服同 ID 的正式描述，原本只查 `explicit.stat_*` 的 1,508 筆待核對來源已有 8 筆可在新增表找到。更新包逐表檢查並保留 r6 資料。

- `affix_effect_name` 保存官方效果 ID 的名稱及區域正式描述。單獨名稱表示技能存在。明示 20 或 30 等表示技能等級條件。
- `affix_effect_link` 保存 8 個凍結的池記錄、後綴、族群、技能等級和獸園來源。`affix_effect_source` 保存該來源參考及空後綴與基底旗標。指定基底仍須驗證實際可做性。物品具備相同的授予技能效果，也可能來自傳奇或其他來源。
- 參考解析可把「紫晶戒指、生命至少70、三抗總和39、30等傲貓祝福」解析為基底、總生命下限、三抗合計下限及指定技能等級。它支援分隔後的詞綴子句。任意連寫仍需擴充，未能辨識的文字會保留。靜態官方效果識別與市場上可用的等級篩選仍需各自驗證。

[編年史獸園配方](https://poedb.tw/tw/Bestiary_Recipe) · [編年史獸園祝福](https://poedb.tw/tw/Aspect) · [編年史詞綴表](https://poedb.tw/tw/Modifiers_list)

## 主機驗證

由專案根目錄執行，`r6/` 為解壓的格式 2 封裝。

```sh
kb=android-reader/knowledge/gpt-pure
python3 "$kb/aspect-affix/aspects.py" build r6 aspect-final
python3 aspect-final/make_zip.py GPT-Pure-POE1-330-20261126-handoff.2.zip
python3 "$kb/aspect-affix/verify.py" aspect-final/catalog.sqlite \
  GPT-Pure-POE1-330-20261126-r6.zip GPT-Pure-POE1-330-20261126-handoff.2.zip
```

7 組效果查找、雙語反查、複合句與拒絕模糊詞、反向要求保留、實際兩版包更新及回滾通過。Android 和正式市場待驗證。本批只跑相應的主機驗證。實際輸出見 [evidence.json](evidence.json)。

ZIP 5,763,669 bytes，SHA-256 `86f07dac30d982ac19762398ce7294913debaa0d490eaf6546e04747c4fd77e9`。
