@echo off
setlocal
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0EXPORT.ps1" -Mode %1
exit /b %ERRORLEVEL%
