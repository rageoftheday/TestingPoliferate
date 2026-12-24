@echo off
setlocal
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0RUN.ps1" -Mode %*
exit /b %errorlevel%
