"""v0.6 本機自主戰鬥引擎（離線原型）。

state     統一戰場狀態（含每欄信心值）
tiles     格子 ↔ 螢幕座標（移植 MAA 使用的 Arknights-Tile-Pos 投影，讀使用者本機 MAA 資源）
vision    重用 MAA 的 ONNX 模型（onnxruntime：CUDA 優先、CPU 備援）＋ OpenCV 血條／敵人基線
advisor   即時戰術決策：漏怪攔截 > 殘血救援 > 費用分配與動態部署 > 技能時機 > 收藏品協同
tracker   動作確認：只在下一幀確認成功後才提交狀態；退避；斷路器交回 MAA 原生邏輯
protocol  MaaCore 測試版插件 ↔ 本機顧問的 JSON Lines 協定（localhost）
simloop   v0.5 模擬器閉環（感知雜訊、動作失敗注入）、錄製與回放
report    結構化戰報（漏怪、部署失敗、費用不足、技能誤判、陣亡、低信心、交接異常）
"""
