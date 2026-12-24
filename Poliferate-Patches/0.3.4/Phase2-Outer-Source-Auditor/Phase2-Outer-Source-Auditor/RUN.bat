@echo off
setlocal
if "%~1"=="" (echo Usage: RUN.bat DRY-RUN ^| EXPORT & exit /b 2)
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0AUDIT.ps1" -Mode "%~1"
exit /b %ERRORLEVEL%
