# 共同詞綴概念的英繁雙向搜尋

基準 `2f3269dfa96fe4b1e9e89aa7636fb6b33530e139`，格式 2 handoff.15。查詢入口 `concept_lookup.py <catalog.sqlite> <名稱或ID>` 從既有 reviewed 概念做精確雙向比對。由官方 Stat ID 連雙服快照，不用機翻補 ID。不確定時回傳所有精確概念。詞綴適用範圍及生成合法性仍由原型分開核對。

「MS」「Movement Speed」「移動速度」「移速」「跑速」都能回到 `movement_speed`，正式 ID `explicit.stat_2250533757`，台服「增加 #% 移動速度」、國際服「#% increased Movement Speed」。MS 及移速保留語言、版本、使用條件、歧義、證據連結、來源權利與可信度。MS 需明示百分比且鞋子類別；移速同樣需鞋子類別。召喚物語境、時長同形、不明切分保留原文；不從數字中途起算。現有舊詞仍使用原證據，未補造玩家出處。

實際用法交叉核對自國際服簡寫及台服交易教學。本文保存單一詞語及事實對應，不複製詞表編排與敘述。 [PoE Wiki 簡寫](https://www.poewiki.net/wiki/Guide:Community_shorthand) · [台服玩家交易教學](https://forum.gamer.com.tw/Co.php?bPage=0&bsn=18966&sn=611661&subbsn=14)

三則逐字公開片段在 `bilingual-stat-public-cases.json`，研究者同時收集和標註，包含別名來源範例，不列獨立盲測。標註移速數字跨度 0/3→3/3，完整離線條件保持 0/3，因原文仍有其他未核對內容。舊版已把公開句中的 T2 誤綁為移速 2，本批仍留待修理。另三筆合成同義組合的交易 JSON 與正式名稱一致，八筆負例均擋下。31 筆舊回歸仍為 17/17 完整、14/14 拒答、0 錯配計畫。查詢未送出，Android 未測。

重現使用 `verify_bilingual_stat.py <catalog.sqlite> <baseline semantic_plan.py>`；凍結片段 SHA-256 `6469d4398bd58c11117a4fc981e3d2b5c399fe18c1e24e57744262c60a01e2f0`。檢查已安裝的 pyparsing 3.3.2，簡單結構式比較可重用，但需先完成原句斷詞與遊戲語意。Lark、Shopify 搜尋語法同樣適合之後處理語意已確定的布林／比較結構。保留現有五層。新增內容存在解析器側車，SQLite 與格式 2 包沒有變動。
