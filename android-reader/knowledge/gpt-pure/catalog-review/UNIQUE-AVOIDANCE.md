# 風暴籠罩與先祖預視 · handoff.14

從 `2c623fc` 與 handoff.13 接續，把傳奇機制連到可搜尋的裝備詞綴。主機原型輸入雙服的正式名稱時，可回傳基底、傳奇正式機制 ID、玩家搭配可查的輸入詞綴與穢生版本差異。

| 裝備 | 一般版機制 | 可供搭配研究的正式輸入 |
| --- | --- | --- |
| 風暴籠罩／Stormshroud | 感電避免詞綴套用到全部元素異常，鎖定池為 `explicit.stat_2543019543` | 避免被感電，`explicit.stat_1871765599` |
| 先祖預視／Ancestral Vision | 法術壓抑率詞綴的 50% 同時算入元素異常避免，鎖定池為 `explicit.stat_2401345409` | 壓抑法術傷害率，`explicit.stat_3680664274` |

穢生風暴籠罩有兩個替換方向，其中更換原本閃電抗性的版本保留避免機制。穢生先祖預視有三個替換方向，其中更換敏捷的版本保留原避免機制。機制來自裝備上的角色層詞綴；實際可用效果由版本、角色詞綴與條件共同決定。兩服正式名稱及機制 ID 經鎖定快照和 PoB 池驗證，穢生替換內容出自編年史。 [風暴籠罩](https://poedb.tw/tw/Stormshroud) · [先祖預視](https://poedb.tw/tw/Ancestral_Vision)

原型將搭配知識放在獨立的角色機制欄位，搜尋傳奇珠寶時保持原句實際指定的物等或腐化等條件。當使用者還要求穢生或角色免疫等未確認的條件時停止輸出。尚待驗證穢生具體版本的官方交易篩選，以及角色總避免機率。

6 組新例四組正常預覽、兩組保留待確認；handoff.13 既有避免詞綴的複合搜尋通過。另通過 handoff.13 → handoff.14 實際匯入及回滾、壞包拒絕、舊表保留及 957 筆舊知識核對。真實掛單和 Android 手機仍待驗證。

[完整格式 2 更新包 handoff.14](https://chatgpt.com/library?file_id=libfile_dbf0e7b56d1481918ce920874d496400&account_id=personal)。SHA-256 為 `4eb4bcc8ca0cd80efe8ffa5d6668bf3f17862ad7c1d9bdde13a0ab3fe84925a1`。原配解析器為加入本紀錄的提交，證據見 `unique-avoidance-evidence.json` 與 `unique-avoidance-rollback.json`。
