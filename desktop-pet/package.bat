@echo off
rem 打包「解壓即用」的測試版資料夾 dist\PoePet\（PoePet.exe + pet\ 動畫素材 + 啟動.bat）。
rem 再把 dist\PoePet 整個資料夾壓成 zip 即可交給別人；解壓後雙擊「啟動桌寵.bat」。
setlocal
cd /d "%~dp0"
call build.bat
if errorlevel 1 exit /b 1
if exist dist\PoePet rmdir /s /q dist\PoePet
mkdir dist\PoePet\pet
copy /y bin\PoePet.exe dist\PoePet\ >nul
xcopy /y /q data\pet\* dist\PoePet\pet\ >nul
copy /y NOTICE.txt dist\PoePet\ >nul
copy /y MANUAL-TEST.md dist\PoePet\ >nul
copy /y Diagnose-PoePet.bat dist\PoePet\ >nul
> dist\PoePet\Start-PoePet.bat echo @echo off
>> dist\PoePet\Start-PoePet.bat echo cd /d "%%~dp0"
>> dist\PoePet\Start-PoePet.bat echo start "" "PoePet.exe"
echo Packaged: dist\PoePet
