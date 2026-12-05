@echo off
rem 桌寵動畫移植測試（Windows，使用內建 csc.exe）。結束碼 0 = 全部通過。
setlocal
cd /d "%~dp0\.."
set CSC=%WINDIR%\Microsoft.NET\Framework64\v4.0.30319\csc.exe
if not exist "%CSC%" set CSC=%WINDIR%\Microsoft.NET\Framework\v4.0.30319\csc.exe
"%CSC%" /nologo /out:tests\pettests.exe ^
  /resource:data\affix-mods.tsv.gz,PoePet.affix-mods.tsv.gz ^
  /resource:data\bases.tsv.gz,PoePet.bases.tsv.gz ^
  /resource:data\base-names-tw.tsv.gz,PoePet.base-names-tw.tsv.gz ^
  /r:System.Web.Extensions.dll /r:System.Security.dll /r:System.Windows.Forms.dll /r:System.Drawing.dll ^
  tests\PetTests.cs src\PetSprite.cs src\PetMotion.cs src\Chronicle.cs src\StatDb.cs src\Affix.cs src\ItemParser.cs src\CopyGate.cs src\Settings.cs
if errorlevel 1 exit /b 1
tests\pettests.exe
exit /b %errorlevel%
