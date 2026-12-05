@echo off
rem Build PoePet.exe with the C# compiler that ships with Windows (no install needed).
setlocal
cd /d "%~dp0"
set CSC=%WINDIR%\Microsoft.NET\Framework64\v4.0.30319\csc.exe
if not exist "%CSC%" set CSC=%WINDIR%\Microsoft.NET\Framework\v4.0.30319\csc.exe
if not exist "%CSC%" (
  echo Cannot find csc.exe. Please enable .NET Framework 4.x in Windows Features.
  pause
  exit /b 1
)
if not exist bin mkdir bin
"%CSC%" /nologo /target:winexe /optimize+ /out:bin\PoePet.exe /r:System.Windows.Forms.dll /r:System.Drawing.dll /r:System.Web.Extensions.dll /r:System.Security.dll src\*.cs
if errorlevel 1 (
  echo Build failed.
  pause
  exit /b 1
)
echo Build OK: bin\PoePet.exe
