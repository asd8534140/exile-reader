@echo off
rem Regression tests on Windows (uses the built-in csc.exe). Exit code 0 = all passed.
setlocal
cd /d "%~dp0\.."
set CSC=%WINDIR%\Microsoft.NET\Framework64\v4.0.30319\csc.exe
if not exist "%CSC%" set CSC=%WINDIR%\Microsoft.NET\Framework\v4.0.30319\csc.exe
"%CSC%" /nologo /define:TEST /out:tests\tests.exe ^
  /resource:data\affix-mods.tsv.gz,PoePet.affix-mods.tsv.gz ^
  /resource:data\bases.tsv.gz,PoePet.bases.tsv.gz ^
  /resource:data\base-names-tw.tsv.gz,PoePet.base-names-tw.tsv.gz ^
  /r:System.Web.Extensions.dll /r:System.Security.dll /r:System.Windows.Forms.dll /r:System.Drawing.dll ^
  tests\RegressionTests.cs src\ItemParser.cs src\StatDb.cs src\Settings.cs src\Http.cs src\TradeClient.cs src\BuyClient.cs src\Affix.cs src\CopyGate.cs
if errorlevel 1 exit /b 1
tests\tests.exe
exit /b %errorlevel%
