@echo off
setlocal
set "MODE=%~1"
if "%MODE%"=="" set "MODE=DRY-RUN"
set "WORKSPACE=%~2"
if "%WORKSPACE%"=="" set "WORKSPACE=D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main"
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0PHASE2C-TESTS.ps1" -Mode "%MODE%" -Workspace "%WORKSPACE%"
exit /b %ERRORLEVEL%
