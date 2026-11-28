# 授予技能詞綴的正式文字連結

從前版 1,500 筆未連結的來源中找出 86 筆單行授予技能詞。84 筆能以完整英文描述或唯一等級占位模板核對雙服官方描述，對應 61 個官方效果 ID。其餘 2 筆保留。總剩餘 1,416 筆有待核對。這是既有來源池的文字覆蓋率。

`affix_grant_wording_link` 提供來源紀錄與雙服效果的雙向查詢。官方效果可以有多個技能等級、詞綴來源或傳奇版本，仍需獨立核對基底、生成及市場支援。既有術語、獸園來源、自然階級及其他 SQLite 表逐表確認存留。

抽核 [頑皮裂齒獸](https://poedb.tw/us/Maw_of_Mischief)、[多里亞尼之拳](https://poedb.tw/tw/Doryanis_Fist)、[冰風暴](https://poedb.tw/us/Icestorm)。實際證據、逐列雙服鍵與雙版回滾見 [evidence.json](evidence.json)，來源與統計見 [freeze.json](freeze.json)。主機驗證成功匯入、拒絕壞包及回滾；手機與市場仍待查。

[完整 ZIP](https://chatgpt.com/library?file_id=libfile_7aeafe26d8fc8191be5f532e632ce48a&account_id=personal) · 5,768,011 bytes · SHA-256 `f1440bcd66496c2844b87a87c6883be339d7cb16f8ab682a79b31a48abaa3123`。

解壓 handoff.2 至 `aspect-final/` 後，可由專案根目錄執行下列指令重現。

```sh
kb=android-reader/knowledge/gpt-pure
python3 "$kb/granted-skill/audit.py" aspect-final grant-final
python3 grant-final/make_zip.py GPT-Pure-POE1-330-20261126-handoff.3.zip
python3 "$kb/granted-skill/verify.py" GPT-Pure-POE1-330-20261126-handoff.2.zip \
  GPT-Pure-POE1-330-20261126-handoff.3.zip
```
