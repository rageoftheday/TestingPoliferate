@echo off
setlocal EnableExtensions
set "ROOT=D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main"
if not "%~2"=="" set "ROOT=%~2"
set "MODE=%~1"
if "%MODE%"=="" set "MODE=DRY-RUN"
set "TARGET=%ROOT%\engine\forge\forge-ai\src\main\java\forge\ai\ComputerUtilCombat.java"
set "BACKUP=%ROOT%\phase2c-preview-backup\ComputerUtilCombat.java"
if /I "%MODE%"=="TEST" goto test
if /I "%MODE%"=="ROLLBACK" goto rollback
if not exist "%TARGET%" (echo ERROR: Missing %TARGET% & exit /b 2)
where powershell >nul 2>&1 || (echo ERROR: PowerShell missing & exit /b 2)
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0PHASE2C.ps1" -Mode "%MODE%" -Target "%TARGET%" -Backup "%BACKUP%"
exit /b %errorlevel%
:test
if not exist "%ROOT%\engine\forge\pom.xml" (echo ERROR: Forge pom.xml missing & exit /b 2)
pushd "%ROOT%\engine\forge"
call mvn -pl forge-gui-desktop -am -Dtest=BasicBlockTests -Dsurefire.failIfNoSpecifiedTests=false test
set "RESULT=%errorlevel%"
popd
exit /b %RESULT%
:rollback
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0PHASE2C.ps1" -Mode ROLLBACK -Target "%TARGET%" -Backup "%BACKUP%"
exit /b %errorlevel%
