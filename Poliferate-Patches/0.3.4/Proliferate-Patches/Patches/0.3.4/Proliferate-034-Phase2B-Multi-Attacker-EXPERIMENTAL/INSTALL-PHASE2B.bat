@echo off
setlocal EnableExtensions
set "MODE=%~1"
set "ROOT=%~2"
set "REL=engine\forge\forge-gui-desktop\src\test\java\forge\ai\blocking\BasicBlockTests.java"
set "BACKUP=%~dp0BasicBlockTests.before-phase2b.bak"
if not defined ROOT goto usage
if not exist "%ROOT%\%REL%" (echo ERROR: Development source not found & exit /b 2)
where git >nul 2>&1 || (echo ERROR: git required & exit /b 2)
if /I "%MODE%"=="DRY-RUN" goto dry
if /I "%MODE%"=="APPLY" goto apply
if /I "%MODE%"=="ROLLBACK" goto rollback
if /I "%MODE%"=="TEST" goto test
goto usage
:dry
pushd "%ROOT%" || exit /b 2
git apply --check "%~dp0BasicBlockTests-Phase2B.patch"
set "RC=%ERRORLEVEL%"
popd
if not "%RC%"=="0" (echo DRY-RUN FAILED: patch not applicable; confirm Phase2 test is installed & exit /b 1)
echo DRY-RUN OK
exit /b 0
:apply
if exist "%BACKUP%" (echo ERROR: Backup already exists; refusing overwrite & exit /b 2)
pushd "%ROOT%" || exit /b 2
git apply --check "%~dp0BasicBlockTests-Phase2B.patch" || (popd & exit /b 1)
copy /Y "%REL%" "%BACKUP%" >nul || (popd & exit /b 2)
git apply "%~dp0BasicBlockTests-Phase2B.patch"
set "RC=%ERRORLEVEL%"
popd
if not "%RC%"=="0" (echo APPLY FAILED; backup preserved & exit /b 1)
echo APPLY OK: Phase 2B test added. Backup: "%BACKUP%"
exit /b 0
:rollback
if not exist "%BACKUP%" (echo ERROR: No Phase2B backup found & exit /b 2)
copy /Y "%BACKUP%" "%ROOT%\%REL%" >nul || exit /b 1
del "%BACKUP%"
echo ROLLBACK OK: Phase2B test removed, earlier Phase2 test preserved
exit /b 0
:test
pushd "%ROOT%\engine\forge" || exit /b 2
call mvn -pl forge-gui-desktop -am test "-Dtest=BasicBlockTests" "-Dsurefire.failIfNoSpecifiedTests=false" > "%~dp0phase2b-maven.log" 2>&1
set "RC=%ERRORLEVEL%"
popd
type "%~dp0phase2b-maven.log" | findstr /C:"Tests run:" /C:"BUILD SUCCESS" /C:"BUILD FAILURE" /C:"Failures:" /C:"Errors:"
echo Full log: "%~dp0phase2b-maven.log"
exit /b %RC%
:usage
echo Usage: %~nx0 DRY-RUN^|APPLY^|TEST^|ROLLBACK "D:\Poliferate-Patches\0.3.4\...\Proliferate-main"
exit /b 2
