# 單行與多行詞綴的正式用語核對

以 handoff.3 的 1,416 筆未連結來源核對完整描述。新增 200 筆對應到 25 個雙服的官方詞綴 ID，含 3 筆完整多行描述。另 4 筆有多個候選，保留在證據，未建立唯一連結。剩餘 1,216 筆待核對。原池 15,001 筆的累計已連結記錄為 13,785 筆，包含舊雜湊連結、獸園與兩批正式文字連結。此數字僅表示目前來源池的連結覆蓋率。

比對保留正負號、完整描述、換行和效果次序。只將原始資料明示的括號數值區間轉為官方佔位。多行必須整組對上。「冰緩匯流」的帶選項官方鍵可反查勢力來源，選項鍵仍需經正式交易接口核對。完整描述命中只建立語意與原始來源的連結，生成合法性、歷史版本或可交易性獨立核對。

[編年史詞綴表](https://poedb.tw/us/Modifiers_list) · [編年史匯流](https://poedb.tw/us/Conflux) · [編年史直覺之躍](https://poedb.tw/us/Intuitive_Leap)

逐列檢查雙服官方鍵、樣例正反查、歧義保留、前版逐表保存，以及實際 handoff.3 ↔ handoff.4 更新與回滾通過。主機驗證也通過壞包拒絕。見 [查找紀錄](link-scan.json) 與 [實際結果](evidence.json)。Android 及正式市場仍待驗證。

[完整 ZIP](https://chatgpt.com/library?file_id=libfile_8939b968560881919baba5c0c348c75c&account_id=personal) · 5,772,953 bytes · SHA-256 `de4b52bc318e1890427ba3a6b959ea0b68696ea0641e364944066d248319ff2e`。

```sh
kb=android-reader/knowledge/gpt-pure
python3 "$kb/stat-wording/audit.py" grant-final wording-final > /tmp/poe-wording-scan.json
python3 wording-final/make_zip.py GPT-Pure-POE1-330-20261126-handoff.4.zip
python3 "$kb/stat-wording/verify.py" GPT-Pure-POE1-330-20261126-handoff.3.zip \
  GPT-Pure-POE1-330-20261126-handoff.4.zip /tmp/poe-wording-scan.json
```
