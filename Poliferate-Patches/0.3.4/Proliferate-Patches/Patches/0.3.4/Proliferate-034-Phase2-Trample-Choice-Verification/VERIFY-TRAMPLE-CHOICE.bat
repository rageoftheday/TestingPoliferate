@echo off
setlocal
if "%~1"=="" (
 echo Usage: %~nx0 "SOURCE_ROOT"
 exit /b 2
)
where powershell.exe >nul 2>&1 || (echo ERROR: PowerShell unavailable& exit /b 3)
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0VERIFY-TRAMPLE-CHOICE.ps1" -SourceRoot "%~1"
exit /b %errorlevel%
