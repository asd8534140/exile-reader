# 多階段攻略閱讀器 · Issue #20

`GuideDocument` 保存原網址、明示的版本與作者、階段文字、獨立繁中欄位與對應 PoB。 `GuideReaderPanel` 可放在目前主畫面或浮窗的滾動區內。 `GuideProgress` 保存來源連結、所選階段與收藏，變體各自保留。讀取及翻譯透過使用者貼入或明確允許的資料來源，這個模組沒有網路、翻譯 API 或自動查價。

## 來源驗證

| 來源 | 2026-11-26 驗證與處理 |
| --- | --- |
| Mobalytics | 指定正火變體的公開頁回 HTTP 200。保留完整 query，辨認其中的 `activeVariantId`，由原站處理可用變體與「Copy PoB」。網頁內部資料沒有驗證為可供 App 抓取及重散布的公開攻略 API。 [原站條款](https://mobalytics.gg/terms/) |
| Maxroll | PoE 攻略入口回 HTTP 200。攻略連結以原站閱讀，已分享的 Maxroll PoB 由現有 `PobSources` 處理。 [原站](https://maxroll.gg/poe/build-guides) |
| Pohx | 官方首頁回 HTTP 200，可由原站閱讀。版本與階段以作者標明為準。 [原站](https://pohx.net/) |
| pobb.in | 當作 PoB 分享站。Issue #9 截圖轉錄的 `Ba_RuRYbOY_f` 原始碼頁回 HTTP 404，這筆不可當計算對照。 [分享站](https://pobb.in/) |

## Android 接線

1. 實例化 `GuideReaderPanel`；將 `openOriginal` 接既有原站瀏覽，`importPob` 接已有 PoB 匯入流程，`saveReading` 接 `GuideProgress.remember`。原站可用變體由該站提供，貼入模式支援使用者用 `## 標題` 標出實際階段。
2. `pasteOriginal` 由使用者主動貼入，傳給 `GuideDocument.fromPaste`。作者、日期或版本未知時可留空。對應 PoB 分享碼由使用者明確貼入相同階段，原文和繁中分開保存；匯入後由現有 PoB 顯示真實技能及裝備。
3. 手機驗收以指定 Mobalytics 正火 variant 開原站、合法貼入兩階段文字、切換重開保留位置、只在已確認 PoB 時顯示匯入，並在浮窗檢查選單與剪貼簿。發行版不得內建原網站整篇攻略。
