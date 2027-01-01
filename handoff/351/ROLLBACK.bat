@echo off
setlocal DisableDelayedExpansion
set "src=%~1"
if not defined src set /p "src=Full 0.3.9 source path without quotes: "
if not defined src exit /b 1
py -3 "%~dp0patch.py" ROLLBACK "%src%"
set "rc=%errorlevel%"
pause
exit /b %rc%
