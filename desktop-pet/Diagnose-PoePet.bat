@echo off
chcp 65001 >nul
title POE 桌寵 - 啟動診斷（視窗不會自動關閉）
cd /d "%~dp0"
echo ==================================================
echo  POE 桌寵 啟動診斷
echo ==================================================
echo.
set EXE=
if exist "%~dp0PoePet.exe" set EXE=%~dp0PoePet.exe
if not defined EXE if exist "%~dp0bin\PoePet.exe" set EXE=%~dp0bin\PoePet.exe
if not defined EXE if exist "%~dp0build.bat" (
  echo 找不到 PoePet.exe，正在用 Windows 內建編譯器現場編譯…
  call "%~dp0build.bat"
  if exist "%~dp0bin\PoePet.exe" set EXE=%~dp0bin\PoePet.exe
)
if not defined EXE (
  echo [錯誤] 找不到 PoePet.exe。請確認壓縮檔已完整解壓，並把這個腳本放在 PoePet.exe 旁邊。
  goto :end
)
echo [1/7] 程式位置：%EXE%
echo.
echo [2/7] Windows 版本：
ver
echo.
echo [3/7] .NET Framework 4.x（需要 Release 值 378389 以上）：
reg query "HKLM\SOFTWARE\Microsoft\NET Framework Setup\NDP\v4\Full" /v Release 2>nul | find "Release"
if errorlevel 1 echo [警告] 讀不到 .NET Framework 4.x，請到「Windows 功能」開啟 .NET Framework 4.8 進階服務。
echo.
echo [4/7] 動畫素材資料夾：
set PETOK=
if exist "%~dp0pet\manifest.json" set PETOK=%~dp0pet
if not defined PETOK if exist "%~dp0data\pet\manifest.json" set PETOK=%~dp0data\pet
if not defined PETOK if exist "%~dp0..\data\pet\manifest.json" set PETOK=%~dp0..\data\pet
if defined PETOK ( echo OK：%PETOK% ) else ( echo [錯誤] 找不到 pet\manifest.json（pet 資料夾必須和 PoePet.exe 放在一起、要完整解壓） )
echo.
echo [5/7] 檢查是否被 Windows 標記為「從網路下載」（會被 SmartScreen/防毒靜默擋下）：
powershell -NoProfile -Command "$s = Get-Item -LiteralPath '%EXE%' -Stream Zone.Identifier -ErrorAction SilentlyContinue; if ($s) { Write-Host '偵測到下載標記，正在解除（Unblock-File）…'; Get-ChildItem -LiteralPath '%~dp0' -Recurse -File | Unblock-File; Write-Host '已解除。' } else { Write-Host '沒有下載標記。' }"
echo.
echo [6/7] 目前是否已有 PoePet.exe 在執行：
tasklist /FI "IMAGENAME eq PoePet.exe" | find /I "PoePet.exe"
if errorlevel 1 echo 沒有。
echo.
echo [7/7] 自我測試（會短暫開出桌寵視窗約 5 秒、播動畫、測剪貼簿，然後自動關閉）…
start "" /wait "%EXE%" --selftest
echo 自我測試結束碼：%errorlevel%（0 = 全部通過）
echo.
echo ---------- startup.log（最後 40 行）----------
powershell -NoProfile -Command "$p = Join-Path $env:APPDATA 'PoePet\startup.log'; if (Test-Path $p) { Get-Content $p -Tail 40 -Encoding UTF8 } else { Write-Host '（沒有 startup.log：代表 PoePet.exe 連第一行都沒執行到 → 多半是被防毒/SmartScreen 擋下、或 .NET Framework 缺少、或檔案損毀）' }"
echo.
echo ---------- error.log（最後 20 行）----------
powershell -NoProfile -Command "$p = Join-Path $env:APPDATA 'PoePet\error.log'; if (Test-Path $p) { Get-Content $p -Tail 20 -Encoding UTF8 } else { Write-Host '（沒有 error.log）' }"
echo.
echo 紀錄檔位置：%APPDATA%\PoePet\startup.log 與 error.log
echo 請把這個視窗的內容截圖，或把上面兩個檔案交給開發者。
:end
echo.
echo 診斷完成。這個視窗不會自動關閉，要關請直接按右上角 X。
cmd /k
