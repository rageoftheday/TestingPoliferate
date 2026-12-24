@echo off
setlocal
set "MODE=%~1"
if "%MODE%"=="" set "MODE=DRY-RUN"
set "WORKSPACE=%~2"
if "%WORKSPACE%"=="" set "WORKSPACE=D:\Poliferate-Patches\0.3.4"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0PHASE2D-CLASSIFIER.ps1" -Mode "%MODE%" -Workspace "%WORKSPACE%"
exit /b %ERRORLEVEL%
