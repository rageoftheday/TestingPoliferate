@echo off
setlocal
set "SCRIPT=%~dp0PHASE2.ps1"
if not exist "%SCRIPT%" (echo Missing PHASE2.ps1 & exit /b 2)
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%SCRIPT%" %*
exit /b %ERRORLEVEL%
