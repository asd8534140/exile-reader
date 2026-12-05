@echo off
rem Build bin\PoePet.exe with the C# compiler that ships with Windows (no install needed).
setlocal
cd /d "%~dp0"
set CSC=%WINDIR%\Microsoft.NET\Framework64\v4.0.30319\csc.exe
if not exist "%CSC%" set CSC=%WINDIR%\Microsoft.NET\Framework\v4.0.30319\csc.exe
if not exist "%CSC%" (
  echo Cannot find csc.exe. Please enable .NET Framework 4.x in Windows Features.
  if not "%CI%"=="true" pause
  exit /b 1
)
if not exist bin mkdir bin
"%CSC%" /nologo /target:winexe /optimize+ /out:bin\PoePet.exe ^
  /resource:data\affix-mods.tsv.gz,PoePet.affix-mods.tsv.gz ^
  /resource:data\bases.tsv.gz,PoePet.bases.tsv.gz ^
  /resource:data\base-names-tw.tsv.gz,PoePet.base-names-tw.tsv.gz ^
  /r:System.Windows.Forms.dll /r:System.Drawing.dll /r:System.Web.Extensions.dll /r:System.Security.dll src\*.cs
if errorlevel 1 (
  echo Build failed.
  if not "%CI%"=="true" pause
  exit /b 1
)
echo Build OK: bin\PoePet.exe
