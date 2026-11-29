# 前綴、後綴催化品質與腐化狀態

解析器版本為本紀錄所在提交，格式 2 資料包沿用 handoff.15。左旋／Sinistral 的前綴品質對應雙服 `pseudo.pseudo_jewellery_prefix_quality`，右旋／Dextral 的後綴品質對應 `pseudo.pseudo_jewellery_suffix_quality`。兩者有戒指、項鍊、腰帶的明示適用範圍，通貨的品質套用上限為 20%。原型使用既有催化品質規則，能與已腐化、未腐化、空詞綴及屬性總量併查。[左旋](https://poedb.tw/us/Sinistral_Catalyst) · [右旋](https://poedb.tw/us/Dextral_Catalyst)

玷汙催化劑在已腐化飾品套用隨機種類與數量。交易預覽能表達裝備目前的品質類型、數值和腐化狀態。來源限定「由玷汙催化劑取得」保留原文，未見可核對的來源交易欄位。既有 PoB 池描述詞綴類別，無法用於確定催化歷史或隨機種類分布。[玷汙催化劑](https://poedb.tw/us/Tainted_Catalyst)

7 組新例有 3 組完整離線預覽及 4 組待確認。58 組回歸通過。先前的催化分類驗證保留原版本證據，最新版將左旋的舊負例替換成玷汙來源負例。正式掛單及 Android 待實測。接續優先核對跨屬性加權的官方表達，或量測新增規則對離線載入與查詢的影響。
