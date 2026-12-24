@echo off
setlocal EnableExtensions
set "MODE=%~1"
set "ROOT=%~2"
set "REL=engine\patches\forge-ai\src\main\java\forge\ai\AiBlockController.java"
set "BACKUP=%ROOT%\phase2-trample-backup\AiBlockController.java"
if "%MODE%"=="" goto usage
if "%ROOT%"=="" goto usage
if not exist "%ROOT%\%REL%" (echo ERROR: Source not found & exit /b 2)
where git >nul 2>&1 || (echo ERROR: Git required & exit /b 2)
if /I "%MODE%"=="DRY-RUN" goto dry
if /I "%MODE%"=="APPLY" goto apply
if /I "%MODE%"=="ROLLBACK" goto rollback
goto usage
:dry
git -C "%ROOT%" apply --ignore-space-change --check "%~dp0AiBlockController.patch" >nul 2>&1
if not errorlevel 1 (echo DRY-RUN OK & exit /b 0)
git -C "%ROOT%" apply --ignore-space-change --reverse --check "%~dp0AiBlockController.patch" >nul 2>&1
if not errorlevel 1 (echo ALREADY APPLIED & exit /b 0)
echo ERROR: Incompatible source & exit /b 1
:apply
git -C "%ROOT%" apply --ignore-space-change --check "%~dp0AiBlockController.patch" >nul 2>&1 || (echo ERROR: Not compatible or already applied & exit /b 1)
if exist "%BACKUP%" (echo ERROR: Backup exists & exit /b 1)
mkdir "%ROOT%\phase2-trample-backup" || exit /b 1
copy /b "%ROOT%\%REL%" "%BACKUP%" >nul || exit /b 1
git -C "%ROOT%" apply --ignore-space-change "%~dp0AiBlockController.patch" || (echo ERROR: Patch failed; backup retained & exit /b 1)
echo APPLY OK & exit /b 0
:rollback
if not exist "%BACKUP%" (echo ERROR: Missing backup & exit /b 1)
git -C "%ROOT%" apply --ignore-space-change --reverse --check "%~dp0AiBlockController.patch" >nul 2>&1 || (echo ERROR: Source changed; refusing rollback & exit /b 1)
copy /b /y "%BACKUP%" "%ROOT%\%REL%" >nul || (echo ERROR: Restore failed & exit /b 1)
fc /b "%ROOT%\%REL%" "%BACKUP%" >nul 2>&1 || (echo ERROR: Original mismatch & exit /b 1)
echo ROLLBACK OK & exit /b 0
:usage
echo Usage: %~nx0 DRY-RUN^|APPLY^|ROLLBACK "D:\path\to\Proliferate-main"
exit /b 2
