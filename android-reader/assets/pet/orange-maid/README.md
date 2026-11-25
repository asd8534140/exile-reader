# 流亡查閱器橘髮女僕桌寵素材

[Issue #5](https://github.com/asd8534140/exile-reader/issues/5) 的桌寵素材交付。所有動作共用透明 WebP 圖集、192 × 192 像素畫格與 `manifest.json`。每格的定位點為 `[96,180]`，是桌面上的落點。拖曳和坐彈的角色離地高度已畫在畫格內。29 個動作已匯出，Android 播放器與事件接線由 Claude 整合。

## 播放規格

- `schema_version` 為 1。`actions` 以動作 ID 為鍵，`pages` 以 0 起算。`frames[].rect` 依序為左上角 x、y、寬、高，使用像素。頁面檔名相對於本目錄。以 `duration_ms` 逐格設定停留時間。動作的 `duration_ms` 是各格相加的單輪時間。
- `loop` 播完回該動作首格。`hold` 播完停末格，收到事件才切換。`once` 播完交由 App 決定回到目前有效狀態，無狀態時用 `fallback` 指定的 `idle`。連續顯示同一動作時保留時間軸。載入下一張圖集前維持當前畫格。
- 圖集採 6 欄、每頁最多 24 格。單頁最大 1152 × 768，ARGB_8888 解碼上限約 3.38 MiB。依目前動作載入圖集，多頁動作可預載下一頁並釋放已離開的頁。使用明確來源矩形繪製，停留畫格依排程更新。停於末格、視窗隱藏或畫面擷取期間可停止排程，Android 實機需驗證。

## Android 狀態對應建議

| 動作 ID | 事件與播放 |
| --- | --- |
| `idle` · `breathe` · `blink` | 待機以 `idle` 循環，已含呼吸及眨眼。獨立片段可選播。 |
| `think` · `reading` · `searching` · `busy` | 思考、閱讀 OCR 結果、查資料與處理中。工作有效期間循環，結束後由實際事件切換。 |
| `listening` · `asking` | 傾聽與舉手等待確認。播完停末格。 |
| `happy` · `angry` · `error` · `talk` · `coax` · `shy` · `startled` | 情緒和互動回饋。成功可用 `happy`，失敗用 `error`。 |
| `sleep_enter` → `sleep` → `wake` | 入睡一次、睡眠循環、醒來一次。被拖曳時可中斷。 |
| `drag` → `land` | 拖曳中保持懸空姿勢。放開後播落地收勢，貼邊、位移或觸控邏輯由 App 管理。 |
| `tea` · `look_around` · `yawn` · `stretch` | 適合低頻待機選播；有工作或互動事件時可中斷。 |
| `wave` · `jelly_bounce` · `sit_spin` · `lean_dance` | 特殊動作。揮手一次，Q 彈以一輪約四秒循環。兩段轉身動作適合手動選播。 |

事件優先順序建議為拖曳及重要提示、工作狀態、單次回饋、待機選播。事件語意與取消由 App 決定。`writing`、`compact`、`delegating`、`walk`、`run` 依 Issue #5 待對應事件確認。

## 素材來源與驗收

- 待機、表情、喝茶、說話、轉身及睡眠採本專案 v2.0 原創素材。思考取穩定循環段，開心、生氣、說話整理出入場，喝茶調整杯口停留。兩段轉身保留原繪製角度，仍可看見較明顯的角度切換。
- 揮手保留核准版 Dreamina Seedance 2.0 Mini 的 61 格、約 16 fps、一次播放設定。Q 彈採下半身比例修正版 Dreamina Seedance 1.0 Fast 原片，去綠幕與地面陰影，保留連續彈跳，取 48 格、12 fps 定位重播。個別落下姿態仍看得見原片靴尖下垂。
- 14 段新增動作使用同一橘髮女僕母版重繪的獨立關鍵姿勢，搭配可辨識的節奏與合理停留。手部和道具位移可見，部分轉場採刻意簡短的姿勢切換。
- 上游只參考表演、節奏與播放配置。圖集中全部角色、衣裝與道具源自本專案。 [Aboutme-pets Claude 動作與提示詞](https://github.com/hunmer/aboutme-pets/tree/main/pets/claude) · [Claudia-pet 動作配置](https://github.com/kirito1207/claudia-pet/blob/main/characters/claude/character.json)
