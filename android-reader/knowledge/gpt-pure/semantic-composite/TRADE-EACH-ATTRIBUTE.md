# 三項屬性各達門檻

解析器版本為本紀錄所在提交，SQLite 與格式 2 包沿用 handoff.15。鎖定雙服的 `pseudo.pseudo_total_strength`、`pseudo.pseudo_total_dexterity`、`pseudo.pseudo_total_intelligence` 分別是力量、敏捷、智慧總量。編年史說明全能力的三種成分，PoB 池的單項後綴及 `AllAttributes1` 見 `TRADE-ATTRIBUTE-TOTALS.md`。[編年史能力值](https://poedb.tw/us/Attributes)

「力敏智各至少」「三項屬性各」「each attribute」且有正整數下限時，逐項產生 AND 條件，與個別門檻取交集。適用原型能識別的裝備範圍，亦可與穿戴需求和生命併查。單條全能力詞綴、三項相加、任選其一、百分比、零及小數留待確認。只給上限時，缺少某項屬性的市場匹配行為仍待實測。

8 組新驗證含 2 組完整預覽、6 組保留，單項屬性與空詞綴共 16 組回歸通過。市場查詢及 Android 待實測。接續核對顯性全能力詞綴。
