AIROOM v1.6 Cloudflare 免費候選與 r8 選配

從儲存庫建置

  cd airoom-review
  python3 restore-review.py
  python3 v1.6/build.py /tmp/airoom-v16-free-worker
  sh v1.6/verify-free.sh

免費候選預設停用 r8，即使存在舊有綁定也不會呼叫。正式資料查詢只用內嵌資料與既有 D1。未啟用模型時仍可使用本機解析。使用正式 Claude 時沿用既有帳本與預算。隔離驗收全用離線替身。

以下僅供未來 r8 選配：

  python3 v1.6/build.py --enable-r8 /tmp/airoom-v16-r8-worker
  docker build -f v1.6/deployment/Dockerfile.r8 -t airoom-r8:v1.6 .

完整候選 ZIP 同時保存已組裝的 Worker、教學模組與原 D1 SQL，以及上述可復原原始碼。容器啟動完整 CPython r8，沿用凍結的 SQLite 及 BrainPack。Dockerfile 以 airoom-review 為建置上下文，建置前須先復原封存檔。

隔離環境

- 使用現成的隔離 Worker 和隔離 D1。必要時只以原結構及已遮蔽的測試資料初始化隔離 D1。
- 選配 r8 非 loopback 監聽必須從主機秘密設定注入 AIROOM_R8_TOKEN。外部入口由託管端提供 HTTPS，可用 TCP 啟動檢查。保留原有 BrainPack 驗證及掛載設定。
- 選配 Worker 可用既有 AIROOM_R8 服務綁定。使用外部 HTTPS 時，核對 AIROOM_R8_URL 指向以 /plan 結尾的正式 URL，並以 Worker Secret 維持兩端一致的 AIROOM_R8_TOKEN。/lookup 會衍生自同一 URL。既有服務綁定的優先順序高於外部 URL。
- 免費候選先驗空候選理解、唯讀查詢、口語續答、D1 規則重用及預算攔截。模型使用替身，不需將正式模型密鑰帶入隔離 Worker。選配 r8 時另驗 /plan、/lookup、授權失敗及重導拒絕。
- 若正式採用的相容日期超出本機 workerd 支援範圍，在 Cloudflare 隔離 Worker 使用正式相同的日期和旗標重驗。記錄 r8 冷啟動、熱機及並行延遲。Worker 的計畫及檢索分別限 8.5 秒、6.5 秒。

上傳、切換與回滾

- 先唯讀盤點現行版本、流量比例、相容日期、綁定、變數及密鑰名稱，並記錄 r8 版本和服務目標。
- 完成隔離驗收並取得發布核准後，才上傳候選版本。以正式設定保留現有路由、D1 資源與秘密綁定。現行 Worker 繼續承接流量，獨立核准後才切換。
- 回滾以現行版本及比例紀錄為準，先恢復 Worker 版本，再視情況回退 r8。沿用既有相同資料庫與帳本，不做 D1 資料復原或遷移。

本機驗收範圍

free-offline.log 與 free-workerd.log 記錄免費候選的離線驗收。http-smoke-passed.log 記錄先前選配 r8 的驗收，以 workerd、本機 D1、真實 Python HTTP 及模型替身重播的結果。HTTPS Worker 分支透過測試轉接到真實 Python HTTP，正式 TLS 仍待驗收。本機採相容日期 2026-08-06。Docker daemon 與 Cloudflare 帳戶未用於此驗收。
