# 換腦與桌寵整合交接

以小克 v1.27.2 的 `ff69740a98a7aedf579a598deac757500a41e958` 起步，吸收 #35 的桌寵資源與 #37 的 GPT 增量。原考試、OCR、付費 AI、ExileAppraiser、智慧搜尋核心與官方交易 JSON 建構器沿用原分支。無新版 APK、簽章或 TLS 調整。

## 換腦搜尋

主畫面「換腦搜尋」可選小克腦、GPT 腦或雙腦比較。離線畫面並列可讀的解析條件、剩字及待確認狀態，判定是否一致時比對共用核心產出的條件。第一次安裝有這個功能的 App 後，切換、本機 ZIP 匯入及還原不會要求重裝。

每套腦各保存現行與上一版。ZIP 驗證目標腦、原詞庫 SHA-256、增量檔雜湊、交易 ID、相容性及安全的檔案清單。更新從手機選檔，預設無連線。資料包只能增加詞條。打包格式見 `pack-brain.py`，內建 GPT 增量和 #37 的種子、驗收資料一併存檔。版本與雜湊只在診斷中心顯示。

換腦畫面在 `:brains` 程序內，兩套資料逐次交給既有 `SearchKnowledge`／`StatSearch`／`TradeFinder`／`BuildShopping`。原本「幫我找」及浮窗中即時查價仍走既有流程。日後接到既有搜尋及查價時，請小克提供可注入的詞庫快照或使用並行隔離的介面，輸入 `sentence / realm / brain / lexicon revision`，輸出型別化 `Plan / build options / leftover / confirmation / trade JSON`。兩腦比較只產生本機預覽，送網路查價須走原有使用者確認流程。請同步處理玩家自學詞跨程序刷新，防止主畫面教學後另一程序仍讀到舊快取。

## 桌寵和浮窗

- 橘髮女僕原本 29 種動作仍可完整預覽。小克 166 種圖集、8 條音軌保留，基礎包 39.85 MB，其餘可單項或全下載。輪換依已下載清單。兩角色點擊均使用原動畫連續 6 幀並按原 12 fps 播放 500 ms。
- 六項選單在頭頂，設定、預覽、提醒管理使用有界的 Android 浮窗，不呼叫 `startActivity`。查價按鈕打開既有查價頁，玩家再自行貼上物品文字或選擷取。舊的工作列、進階長按和擷取流程繼續提供。
- 收合前釋放鍵盤焦點及取消延後彈鍵盤，保留頁面與幾何資料。浮窗在巨集臨時隱藏時維持不可觸控且窗體 alpha 為零。旋轉、關閉、隱藏時收掉桌寵附屬視窗及過時手勢。畫面外的觸控不應被小選單攔截。
- 裝備辨識與查價詳細時序、資料版本、未辨識項目移到診斷中心的記憶體暫存，不寫入 CSV。原始物品文字仍可由使用者查看。
- Android API 編譯及 JVM 測試覆蓋素材、500 ms 幀序、容許與拒絕的知識庫匯入、16 種焦點狀態。GFN 實機請在直橫屏核對點擊、拖曳、六項選單、縮放、輸入法隱藏、拍照期間的點透、收合後原頁復原及關閉。檢查切換、匯入、還原在程序重啟後是否保持。

## 查價故障待小克處理

[故障重現資料](light-of-meaning-repro.json)保留使用者觀察。AI 讀到「意涵之光」、三相珠寶、範圍大、範圍內天賦增加 6% 混沌傷害。App 卻標成通貨，未帶詞綴，回傳 4,883 筆掛單及 6 混沌石。原始截圖、模型回傳及送出 body 未提供。雜湊鎖定的台服、國際服交易快照均有 `UNIQUE: The Light of Meaning / Prismatic Jewel` 及 `explicit.stat_1313763128`。 [物品與詞綴資料](https://poedb.tw/tw/The_Light_of_Meaning)

1. 從 `OverlayService.aiSnapshot` 及 `ClaudeVision.correctGem / correctHeadings` 記錄原辨識文字與校正後文字（僅本機、經同意）。目前 `correctHeadings` 對宣告「通貨」的輸入會提早返回，須查此案在進入該函式前的標籤，也要追蹤後續是否有分類覆寫。這是程式分支線索，手機實際根因尚未重現。
2. 沿 `ItemText.offer` → `ReaderView.showItemText` → `AppraiserEngine.appraise` → `appraiser/src/entry.ts appraise` 比對正式名、命名空間、稀有度、基底、標準化詞綴及候選 ID。若名／基底匹配傳奇、稀有度卻顯示通貨，須做通則交叉核對；多解或不確定時先要求確認。
3. 用 `entry.ts search(..., send=false)` 拿 `apiToSatisfySearch`、preset、啟用篩選及 `createTradeRequest` 最終內容。確認走一般傳奇物品搜尋、指定傳奇名稱與基底、保留 `explicit.stat_1313763128` 及辨識值 6，界線依選擇的價格語意；範圍大只有官方提供獨立篩選時才列入。屬性未解析或缺失時不要自動把寬泛結果當成估價。
4. 用另一種意涵之光變體、另一件傳奇珠寶、真正的通貨、模糊名稱及國際服語言建立回歸，不寫死裝備、數值、掛單數或價格。比較最終 JSON 與查價路由。
5. 掛單展開從 `ReaderView.renderAppraisal / renderListings` 查搜尋結果是否含可展開的 listings 陣列及 `listingsOpen` 的重繪狀態。交易網頁從 `openTradeSite / openTradeWeb` 查 realm、league、query ID 或 payload、WebView 的導覽及使用者點擊；檢查錯誤提示及外部開啟。保留 TLS 憑證驗證。
6. 照原分工檢查辨識流程、Appraiser、官方 JSON、付費 AI 預算及最終簽署。先用已有快照與測試文字驗證，不加付費呼叫。自動考試先暫停。

## 重新驗證

原驗收及復現命令在 `knowledge/gpt/evidence`、`knowledge/gpt/verify.sh`。整合測試另執行 `knowledge/integration/verify.sh`。兩者所需工具同原考試的 Android API stubs、org.json 及 jsoup。
