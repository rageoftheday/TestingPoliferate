@echo off
setlocal EnableExtensions DisableDelayedExpansion
set "MODE=%~1"
set "ROOT=%~2"
set "PATCH=%~dp0PATCH.patch"
set "BACKUP=%ROOT%\consolidated-034-backup"
set "F1=bridge\test\mtgar\bridge\LiveTests.java"
set "F2=engine\patches\forge-game\src\main\java\forge\game\GameAction.java"
if "%MODE%"=="" goto usage
if "%ROOT%"=="" goto usage
if not exist "%PATCH%" (echo ERROR: PATCH.patch missing & exit /b 2)
if not exist "%ROOT%\%F1%" (echo ERROR: LiveTests.java missing from source root & exit /b 2)
if not exist "%ROOT%\%F2%" (echo ERROR: GameAction.java missing from source root & exit /b 2)
where git >nul 2>&1 || (echo ERROR: Git is required & exit /b 2)
if /I "%MODE%"=="DRY-RUN" goto dry
if /I "%MODE%"=="APPLY" goto apply
if /I "%MODE%"=="ROLLBACK" goto rollback
goto usage
:dry
git -C "%ROOT%" apply --check "%PATCH%" >nul 2>&1
if not errorlevel 1 (echo DRY-RUN OK: Both source changes can be applied & exit /b 0)
git -C "%ROOT%" apply --reverse --check "%PATCH%" >nul 2>&1
if not errorlevel 1 (echo DRY-RUN: Both changes already applied & exit /b 0)
echo ERROR: Source does not match original or fully patched state. No changes made.
exit /b 1
:apply
git -C "%ROOT%" apply --check "%PATCH%" >nul 2>&1
if errorlevel 1 (
 git -C "%ROOT%" apply --reverse --check "%PATCH%" >nul 2>&1
 if not errorlevel 1 (echo ALREADY APPLIED: Both changes present; no changes made & exit /b 0)
 echo ERROR: Patch incompatible or partially applied. No changes made.
 exit /b 1
)
if exist "%BACKUP%" (echo ERROR: Backup folder already exists. Refusing overwrite. & exit /b 1)
mkdir "%BACKUP%\bridge\test\mtgar\bridge" || exit /b 1
mkdir "%BACKUP%\engine\patches\forge-game\src\main\java\forge\game" || exit /b 1
copy /b "%ROOT%\%F1%" "%BACKUP%\%F1%" >nul || (echo ERROR: Backup 1 failed & exit /b 1)
copy /b "%ROOT%\%F2%" "%BACKUP%\%F2%" >nul || (echo ERROR: Backup 2 failed & exit /b 1)
git -C "%ROOT%" apply "%PATCH%"
if errorlevel 1 (echo ERROR: Apply failed. Backups retained in "%BACKUP%" & exit /b 1)
echo APPLY OK: Two source changes installed. Backup: "%BACKUP%"
exit /b 0
:rollback
if not exist "%BACKUP%\%F1%" (echo ERROR: Backup 1 missing & exit /b 1)
if not exist "%BACKUP%\%F2%" (echo ERROR: Backup 2 missing & exit /b 1)
git -C "%ROOT%" apply --reverse --check "%PATCH%" >nul 2>&1
if errorlevel 1 (echo ERROR: Current files differ from expected patched state. No rollback performed. & exit /b 1)
git -C "%ROOT%" apply --reverse "%PATCH%"
if errorlevel 1 (echo ERROR: Reverse patch failed; backups retained & exit /b 1)
fc /b "%ROOT%\%F1%" "%BACKUP%\%F1%" >nul 2>&1
if errorlevel 1 (echo WARNING: LiveTests differs from backup; investigate manually & exit /b 1)
fc /b "%ROOT%\%F2%" "%BACKUP%\%F2%" >nul 2>&1
if errorlevel 1 (echo WARNING: GameAction differs from backup; investigate manually & exit /b 1)
echo ROLLBACK OK: Both originals restored. Backups retained.
exit /b 0
:usage
echo Usage: %~nx0 DRY-RUN^|APPLY^|ROLLBACK "D:\path\to\Proliferate-main"
exit /b 2
