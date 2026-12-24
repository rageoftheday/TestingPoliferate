@echo off
setlocal EnableExtensions
set "MODE=%~1"
set "ROOT=%~2"
if not defined ROOT goto usage
if not exist "%ROOT%\engine\forge\forge-gui-desktop\src\test\java\forge\ai\blocking\BasicBlockTests.java" (
 echo ERROR: Source file not found in "%ROOT%"
 exit /b 2
)
where git >nul 2>&1 || (echo ERROR: git is required & exit /b 2)
set "TARGET=engine\forge\forge-gui-desktop\src\test\java\forge\ai\blocking\BasicBlockTests.java"
set "BACKUP=%~dp0BasicBlockTests.before-phase2.bak"
if /I "%MODE%"=="DRY-RUN" goto dry
if /I "%MODE%"=="APPLY" goto apply
if /I "%MODE%"=="ROLLBACK" goto rollback
goto usage
:dry
pushd "%ROOT%" || exit /b 2
git apply --check "%~dp0BasicBlockTests.patch"
set "RC=%ERRORLEVEL%"
popd
if not "%RC%"=="0" (echo DRY-RUN FAILED: patch does not apply cleanly & exit /b 1)
echo DRY-RUN OK: test patch applies cleanly
exit /b 0
:apply
if exist "%BACKUP%" (echo ERROR: backup already exists; refusing to overwrite & exit /b 2)
pushd "%ROOT%" || exit /b 2
git apply --check "%~dp0BasicBlockTests.patch" || (popd & echo ERROR: patch check failed & exit /b 1)
copy /Y "%TARGET%" "%BACKUP%" >nul || (popd & echo ERROR: backup failed & exit /b 2)
git apply "%~dp0BasicBlockTests.patch"
set "RC=%ERRORLEVEL%"
popd
if not "%RC%"=="0" (echo ERROR: apply failed; backup saved at "%BACKUP%" & exit /b 1)
echo APPLY OK: gameplay regression test added. Backup: "%BACKUP%"
exit /b 0
:rollback
if not exist "%BACKUP%" (echo ERROR: backup not found; refusing unsafe rollback & exit /b 2)
copy /Y "%BACKUP%" "%ROOT%\%TARGET%" >nul || (echo ERROR: restore failed & exit /b 1)
del "%BACKUP%"
echo ROLLBACK OK: original BasicBlockTests.java restored
exit /b 0
:usage
echo Usage: %~nx0 DRY-RUN^|APPLY^|ROLLBACK "D:\Poliferate-Patches\0.3.4\...\Proliferate-main"
exit /b 2
