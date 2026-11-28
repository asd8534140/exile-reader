# 八種催化品質的雙服表達

解析器版本為本紀錄所在提交，SQLite 與格式 2 包沿用 handoff.15。以編年史中英通貨名稱及原始作用說明對照雙服官方 Stat ID。這八種可與能力值、抗性兩種已核對品質套用同一套正下限、飾品範圍及類型互斥規則。[台服催化劑列表](https://poedb.tw/tw/Catalyst) · [國際服列表](https://poedb.tw/us/Catalyst)

| 品質作用範圍 | 台服通貨 | 雙服交易 ID | 適用說明 |
|---|---|---|---|
| 元素傷害 | 洶湧的催化劑 | `pseudo.pseudo_jewellery_elemental_quality` | [來源](https://poedb.tw/us/Turbulent_Catalyst) |
| 法術 | 充能的催化劑 | `pseudo.pseudo_jewellery_caster_quality` | [來源](https://poedb.tw/us/Imbued_Catalyst) |
| 攻擊 | 研磨的催化劑 | `pseudo.pseudo_jewellery_attack_quality` | [來源](https://poedb.tw/us/Abrasive_Catalyst) |
| 防禦 | 冶鍊的催化劑 | `pseudo.pseudo_jewellery_defense_quality` | [來源](https://poedb.tw/us/Tempering_Catalyst) |
| 生命與魔力 | 富饒的催化劑 | `pseudo.pseudo_jewellery_resource_quality` | [來源](https://poedb.tw/us/Fertile_Catalyst) |
| 物理和混沌傷害 | 毒性催化劑 | `pseudo.pseudo_jewellery_physical_chaos_quality` | [來源](https://poedb.tw/us/Noxious_Catalyst) |
| 速度 | 加速催化劑 | `pseudo.pseudo_jewellery_speed_quality` | [來源](https://poedb.tw/us/Accelerating_Catalyst) |
| 暴擊 | 易變催化劑 | `pseudo.pseudo_jewellery_critical_quality` | [來源](https://poedb.tw/us/Unstable_Catalyst) |

上述通貨的原文列出戒指、項鍊及腰帶，品質套用上限 20%，且套用時取代其他類型。PoB 自然池只作詞綴權重與階級來源。裝備面板、詞綴總量及催化品質各自保留查詢數值，左旋、右旋等其他類型需獨立核對。

21 組新例有 16 組雙服複合預覽及 5 組負例。29 組既有品質、各項屬性、顯性全能力及原始權重回歸通過。市場查詢及 Android 未實測。下一輪可優先確認前綴／後綴型催化劑與已腐化飾品的套用差異，再核對能否將其表達為搜尋條件。
