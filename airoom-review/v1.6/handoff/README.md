# AIROOM v1.6 成果交接

v1.6 以 `asd8534140/exile-reader` 的 `work/airoom-codex-handoff` 交接快照為基礎。基礎 commit 為 `6afbbf2dd04fd9035440e089fb211817d698d509`。v1.6 原始碼、離線腳本及架構說明位於 `airoom-review/v1.6/`。

## 從完整 ZIP 離線復原

需要 Python 3.10+ 及支援 `node:sqlite` 的 Node.js 22.13+。ZIP 包含完整交接目錄、封存遊戲資料、r8、既有 BrainPack、v1.6 原始碼、差異和本輪沿用的測試紀錄。

```sh
unzip AIROOM-v1.6-source.zip -d AIROOM-v1.6
cd AIROOM-v1.6/airoom-review
python3 restore-review.py
python3 v1.6/build.py ./airoom-v16-local
```

復原程式從 ZIP 內的分卷解包並核對 SHA-256。v1.6 建置會再核對凍結的 v1.5.3 Worker 與相依檔。兩個步驟都可離線執行。

如日後需要重新驗收，使用 `sh v1.6/verify-offline.sh`。現有驗收結果收錄在 `v1.6/handoff/AIROOM-v1.6-offline.log`。本次交接未重跑測試。

## 從既有 Git checkout 套用差異

在已取得基礎 commit 的儲存庫執行以下命令。請將 PATCH 放在指定的外部路徑。若分支已存在，先確認其內容或改用另一個本機分支名。

```sh
git switch -c work/airoom-v1.6-research 6afbbf2dd04fd9035440e089fb211817d698d509
git apply --check /path/AIROOM-v1.6.patch
git apply /path/AIROOM-v1.6.patch
```

PATCH 保存 v1.6 原始碼、原開發 README 和離線驗收腳本。完整 ZIP 另保存未變動的基礎快照、交接說明與原始測試紀錄。既有驗收為 v1.6 新測試 16/16、相容性測試 20/20，固定 500 題中 368 筆交易 JSON 與原基線一致，獨立 12 題符合預期。模型以離線替身驗收，HTTP 監聽層和正式模型行為仍待另行確認。

本次只保存和交接成果，無付費 API、重新訓練或部署。封存資料採交接版的憑證遮蔽範圍，保留測試假憑證及設定鍵名稱以供離線驗收。
