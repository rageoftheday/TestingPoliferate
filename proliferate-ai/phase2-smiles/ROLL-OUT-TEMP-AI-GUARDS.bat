@echo off
setlocal EnableExtensions
cd /d "%~dp0"
if /I "%~1"=="DRY-RUN" goto dry
if /I "%~1"=="APPLY" goto apply
if /I "%~1"=="ROLLBACK" goto rollback
echo Usage: %~nx0 DRY-RUN^|APPLY^|ROLLBACK "path-to-isolated-forge-source"
exit /b 2
:validate
if "%~2"=="" (echo ERROR: Provide an isolated Forge source path.& exit /b 2)
set "TARGET=%~f2"
if not exist "%TARGET%\forge-ai\src\main\java\forge\ai\AiController.java" (echo ERROR: Not a Forge source checkout.& exit /b 2)
if /I "%TARGET%"=="D:\Proliferate" (echo ERROR: Refusing to modify installed game.& exit /b 2)
exit /b 0
:dry
call :validate %* || exit /b 2
echo DRY-RUN: Would patch "%TARGET%\forge-ai\src\main\java\forge\ai\AiController.java"
echo This only restricts AI casting decisions, not human play or Forge rules.
exit /b 0
:apply
call :validate %* || exit /b 2
where python >nul 2>nul || (echo ERROR: Python is required.& exit /b 2)
set "FILE=%TARGET%\forge-ai\src\main\java\forge\ai\AiController.java"
if exist "%FILE%.pre-phase2-ai-guards.bak" (echo ERROR: Backup already exists; refusing to overwrite.& exit /b 2)
copy /Y "%FILE%" "%FILE%.pre-phase2-ai-guards.bak" >nul || exit /b 1
python "%~dp0apply_phantom_steed_ai_guard.py" "%TARGET%"
if errorlevel 1 (copy /Y "%FILE%.pre-phase2-ai-guards.bak" "%FILE%" >nul & echo ERROR: Patch failed; original restored.& exit /b 1)
echo APPLIED. Backup: "%FILE%.pre-phase2-ai-guards.bak"
exit /b 0
:rollback
call :validate %* || exit /b 2
set "FILE=%TARGET%\forge-ai\src\main\java\forge\ai\AiController.java"
if not exist "%FILE%.pre-phase2-ai-guards.bak" (echo ERROR: No backup to restore.& exit /b 2)
copy /Y "%FILE%.pre-phase2-ai-guards.bak" "%FILE%" >nul || exit /b 1
del "%FILE%.pre-phase2-ai-guards.bak"
echo ROLLED BACK AI guard source.
exit /b 0
