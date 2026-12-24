@echo off
setlocal
cd /d "%~dp0"
set "MODE=%~1"
if "%MODE%"=="" set "MODE=DRY-RUN"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0EXPORT.ps1" -Mode "%MODE%"
exit /b %ERRORLEVEL%
