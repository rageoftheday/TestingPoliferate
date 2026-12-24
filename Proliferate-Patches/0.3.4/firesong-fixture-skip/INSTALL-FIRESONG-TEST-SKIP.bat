@echo off
setlocal EnableExtensions
set "MODE=%~1"
set "ROOT=%~2"
set "PATCH=%~dp0LiveTests.patch"
if "%MODE%"=="" goto usage
if "%ROOT%"=="" goto usage
if not exist "%PATCH%" (echo ERROR: Missing LiveTests.patch & exit /b 2)
if not exist "%ROOT%\bridge\test\mtgar\bridge\LiveTests.java" (echo ERROR: Invalid source root & exit /b 2)
where git >nul 2>&1 || (echo ERROR: Git is required for git apply & exit /b 2)
set "TARGET=%ROOT%\bridge\test\mtgar\bridge\LiveTests.java"
set "BACKUP=%ROOT%\firesong-test-skip-backup\LiveTests.java"
if /I "%MODE%"=="DRY-RUN" goto dry
if /I "%MODE%"=="APPLY" goto apply
if /I "%MODE%"=="ROLLBACK" goto rollback
goto usage
:dry
git -C "%ROOT%" apply --check "%PATCH%" >nul 2>&1
if not errorlevel 1 (echo DRY-RUN OK: patch can be applied & exit /b 0)
git -C "%ROOT%" apply --reverse --check "%PATCH%" >nul 2>&1
if not errorlevel 1 (echo DRY-RUN: Patch is already applied & exit /b 0)
echo ERROR: Source differs from expected baseline; no changes made.
exit /b 1
:apply
git -C "%ROOT%" apply --check "%PATCH%" >nul 2>&1
if errorlevel 1 (
  git -C "%ROOT%" apply --reverse --check "%PATCH%" >nul 2>&1
  if not errorlevel 1 (echo ALREADY APPLIED: No changes made & exit /b 0)
  echo ERROR: Patch incompatible; no changes made.
  exit /b 1
)
if exist "%BACKUP%" (echo ERROR: Backup already exists; refusing to overwrite it & exit /b 1)
mkdir "%ROOT%\firesong-test-skip-backup" 2>nul
copy /y "%TARGET%" "%BACKUP%" >nul || (echo ERROR: Backup failed & exit /b 1)
git -C "%ROOT%" apply "%PATCH%"
if errorlevel 1 (echo ERROR: Apply failed. Backup preserved at "%BACKUP%" & exit /b 1)
echo APPLY OK: Source-only test patch installed. Backup: "%BACKUP%"
exit /b 0
:rollback
if not exist "%BACKUP%" (echo ERROR: No backup found; refusing to guess original contents & exit /b 1)
fc /b "%TARGET%" "%BACKUP%" >nul 2>&1
if not errorlevel 1 (echo ALREADY ROLLED BACK & exit /b 0)
git -C "%ROOT%" apply --reverse --check "%PATCH%" >nul 2>&1
if errorlevel 1 (echo ERROR: Current file has changed since patch; rollback refused to avoid data loss & exit /b 1)
copy /y "%BACKUP%" "%TARGET%" >nul || (echo ERROR: Restore failed & exit /b 1)
echo ROLLBACK OK: Original test runner restored.
exit /b 0
:usage
echo Usage: %~nx0 DRY-RUN^|APPLY^|ROLLBACK "D:\path\to\Proliferate-main"
exit /b 2
