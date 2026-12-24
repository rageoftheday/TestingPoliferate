@echo off
setlocal EnableExtensions DisableDelayedExpansion
set "MODE=%~1"
set "ROOT=%~2"
if "%MODE%"=="" goto usage
if "%ROOT%"=="" goto usage
if not exist "%ROOT%\engine\patches\forge-ai\src\main\java\forge\ai\ComputerUtil.java" (
  echo ERROR: Source root not found. No files changed.
  exit /b 2
)
if /I "%ROOT%"=="D:\Proliferate" (
  echo ERROR: Refusing installed-game path.
  exit /b 2
)
set "PATCH=%~dp0ComputerUtil-PumpCurse-EXPERIMENTAL.patch"
set "SOURCE=%ROOT%\engine\patches\forge-ai\src\main\java\forge\ai\ComputerUtil.java"
set "BACKUP=%ROOT%\phase2d-backup\ComputerUtil.java"
if /I "%MODE%"=="DRY-RUN" goto dry
if /I "%MODE%"=="APPLY" goto apply
if /I "%MODE%"=="ROLLBACK" goto rollback
if /I "%MODE%"=="TEST" goto test
goto usage

:dry
pushd "%ROOT%" || exit /b 2
git apply --check "%PATCH%"
set "RESULT=%ERRORLEVEL%"
popd
if not "%RESULT%"=="0" echo Patch not applicable: it may already be present or source differs.
exit /b %RESULT%

:apply
if exist "%BACKUP%" (
  echo ERROR: Existing backup found. Resolve or rollback before applying again.
  exit /b 2
)
call "%~f0" DRY-RUN "%ROOT%" || exit /b 1
mkdir "%ROOT%\phase2d-backup" 2>nul
copy /b "%SOURCE%" "%BACKUP%" >nul || exit /b 2
pushd "%ROOT%" || exit /b 2
git apply "%PATCH%"
set "RESULT=%ERRORLEVEL%"
popd
if not "%RESULT%"=="0" (
  copy /b /y "%BACKUP%" "%SOURCE%" >nul
  echo ERROR: Apply failed. Source restored from backup.
  exit /b 1
)
echo Candidate applied to development source only. Run Forge tests before promotion.
exit /b 0

:rollback
if not exist "%BACKUP%" (
  echo ERROR: Backup missing. No files changed.
  exit /b 2
)
copy /b /y "%BACKUP%" "%SOURCE%" >nul || exit /b 2
echo Source restored. Backup retained for audit.
exit /b 0

:test
where python >nul 2>nul || (echo Python 3 required for logic-only tests.& exit /b 2)
pushd "%~dp0" || exit /b 2
python -m unittest -v test_pump_curse_logic.py
set "RESULT=%ERRORLEVEL%"
popd
echo NOTE: These are logic tests, not Java compile or gameplay tests.
exit /b %RESULT%

:usage
echo Usage: VERIFY-PUMP-CURSE.bat DRY-RUN^|APPLY^|ROLLBACK^|TEST "D:\Poliferate-Patches\0.3.4\...\Proliferate-main"
exit /b 2
