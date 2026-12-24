@echo off
setlocal EnableExtensions DisableDelayedExpansion
set "MODE=%~1"
set "ROOT=%~2"
if /I not "%MODE%"=="DRY-RUN" if /I not "%MODE%"=="APPLY" if /I not "%MODE%"=="ROLLBACK" goto usage
if "%ROOT%"=="" goto usage
set "REL=engine\patches\forge-game\src\main\java\forge\game\GameAction.java"
set "TARGET=%ROOT%\%REL%"
set "PAYLOAD=%~dp0payload\%REL%"
set "BACKUP=%ROOT%\kiki-log-fix-backup\GameAction.java"
if /I "%ROOT%"=="D:\Proliferate" (echo ERROR: installed game directory is not a source workspace. & exit /b 1)
if not exist "%ROOT%\bridge\test\mtgar\bridge\LiveTests.java" (echo ERROR: not a recognized Proliferate source root. & exit /b 1)
if /I "%MODE%"=="ROLLBACK" goto rollback
if not exist "%TARGET%" (echo ERROR: source file missing. & exit /b 1)
if not exist "%PAYLOAD%" (echo ERROR: package payload missing. & exit /b 1)
where powershell.exe >nul 2>&1 || (echo ERROR: PowerShell unavailable. & exit /b 1)
powershell.exe -NoProfile -Command "if ((Get-FileHash -LiteralPath $env:TARGET -Algorithm SHA256).Hash -ne '77E3244750729B49FF40CFD9BEBD2BFCDF68A7F196A02C81BA0A0BAE3CD3AA58') { exit 1 }"
if errorlevel 1 (echo ERROR: source hash differs from the uploaded 0.3.4 archive; refusing to overwrite local edits; nothing changed. & exit /b 1)
if /I "%MODE%"=="DRY-RUN" (echo DRY-RUN OK: source exists. Review README before APPLY. & exit /b 0)
if exist "%BACKUP%" (echo ERROR: backup already exists; rollback first or preserve it manually. & exit /b 1)
mkdir "%ROOT%\kiki-log-fix-backup" || exit /b 1
copy /b "%TARGET%" "%BACKUP%" >nul || exit /b 1
copy /b "%PAYLOAD%" "%TARGET%" >nul || (echo ERROR: copy failed, restoring backup. & copy /b "%BACKUP%" "%TARGET%" >nul & exit /b 1)
echo APPLY OK: source updated. Original backed up at "%BACKUP%".
echo IMPORTANT: rebuild and test; no game installation was changed.
exit /b 0
:rollback
if not exist "%BACKUP%" (echo ERROR: no backup to restore. & exit /b 1)
copy /b "%BACKUP%" "%TARGET%" >nul || exit /b 1
echo ROLLBACK OK: original source restored. Backup retained for safety.
exit /b 0
:usage
echo Usage: %~nx0 DRY-RUN^|APPLY^|ROLLBACK "source-root"
exit /b 2
