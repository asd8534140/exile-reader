@echo off
rem Double-click to start the POE pet. Builds it on first run if bin\PoePet.exe is missing.
cd /d "%~dp0"
if not exist bin\PoePet.exe call build.bat
if exist bin\PoePet.exe start "" "bin\PoePet.exe"
