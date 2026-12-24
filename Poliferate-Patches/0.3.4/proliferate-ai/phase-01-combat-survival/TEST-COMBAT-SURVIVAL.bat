@echo off
setlocal
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0TEST-COMBAT-SURVIVAL.ps1" %*
exit /b %ERRORLEVEL%
