# 修改紀錄

詳細紀錄（每版一段）在 [android-reader/CHANGES-v1.9.md](android-reader/CHANGES-v1.9.md)，GitHub Release 的說明從那裡取；這裡只列重點。

## 尚未發布

- Android 開發分支加入手動 Release 選項，保留 Actions Artifacts。正式版限定 `main`，測試版用獨立的 Pre-release 標籤。兩種模式都可附上 APK。
- 開發分支新增套件名稱、版本代碼與簽章憑證檢查，測試／正式 Release 都須使用正式簽章。與既有手機安裝版的簽章相容性及實際發布仍待 [Issue #1](https://github.com/asd8534140/exile-reader/issues/1) 驗收。

## 版本紀錄

- **1.24.2**：寶石查價校正、密教獎勵格子表、幫我買 6連／護甲／沒看懂提示。
- **1.24.1**：修好查價（Gradle 打包把 `.gz` 資產改名，物品資料庫讀不到）、編年史表格格子化、收合不重查。
- **1.24.0**：PoB 官方計算程式（LuaJ）進 App，勾狀態看傷害。
- **1.23.0**：首頁四按鈕、PoB 分享連結、mobalytics 經浮窗。
- 更早：見上方詳細紀錄。
