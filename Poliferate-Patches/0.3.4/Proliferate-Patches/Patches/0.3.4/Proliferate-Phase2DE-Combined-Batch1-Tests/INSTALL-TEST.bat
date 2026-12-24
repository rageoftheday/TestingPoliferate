@echo off
setlocal EnableExtensions
set "ROOT=D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main\engine\forge"
set "DEST=%ROOT%\forge-gui-desktop\src\test\java\forge\ai\Phase2DThreatClassifierTest.java"
set "SRC=%~dp0Phase2DThreatClassifierTest.java"
set "BACK=%~dp0backup"
if /I "%~1"=="DRY-RUN" goto CHECK
if /I "%~1"=="APPLY" goto APPLY
if /I "%~1"=="TEST" goto TEST
if /I "%~1"=="ROLLBACK" goto ROLLBACK
echo Usage: %~nx0 DRY-RUN ^| APPLY ^| TEST ^| ROLLBACK
exit /b 2
:CHECK
if not exist "%ROOT%\pom.xml" (echo ERROR: Forge root missing & exit /b 1)
if not exist "%SRC%" (echo ERROR: Patch source missing & exit /b 1)
if not exist "%ROOT%\forge-gui-desktop\src\test\java\forge\ai\AITest.java" (echo ERROR: AI test harness missing & exit /b 1)
if exist "%BACK%\state.txt" (echo ERROR: Previous apply active. Roll back before reapplying. & exit /b 1)
echo Source: %SRC%
echo Target: %DEST%
echo No changes made.
exit /b 0
:APPLY
call "%~f0" DRY-RUN || exit /b 1
if not exist "%BACK%" mkdir "%BACK%" || exit /b 1
if exist "%DEST%" (
  copy /y "%DEST%" "%BACK%\original.java" >nul || exit /b 1
  >"%BACK%\state.txt" echo yes
) else (
  >"%BACK%\state.txt" echo no
)
copy /y "%SRC%" "%DEST%" >nul
if errorlevel 1 (echo ERROR: Copy failed. Run ROLLBACK. & exit /b 1)
echo Applied Phase 2D+2E batch-1 tests. Backup in %BACK%
exit /b 0
:TEST
if not exist "%DEST%" (echo ERROR: Test file missing. Run APPLY. & exit /b 1)
where mvn >nul 2>&1 || (echo ERROR: Maven missing from PATH & exit /b 1)
pushd "%ROOT%" || exit /b 1
call mvn -pl forge-gui-desktop -am "-Dtest=Phase2DThreatClassifierTest,AiIllegalTargetCastTest" "-Dsurefire.failIfNoSpecifiedTests=false" test
set "RC=%ERRORLEVEL%"
popd
exit /b %RC%
:ROLLBACK
if not exist "%BACK%\state.txt" (echo ERROR: No saved rollback state & exit /b 1)
set /p HAD=<"%BACK%\state.txt"
if /I "%HAD%"=="yes" (
  if not exist "%BACK%\original.java" (echo ERROR: Original backup missing & exit /b 1)
  copy /y "%BACK%\original.java" "%DEST%" >nul || exit /b 1
) else (
  if /I "%HAD%"=="no" (
    if exist "%DEST%" del "%DEST%" || exit /b 1
  ) else (echo ERROR: Unknown rollback state & exit /b 1)
)
del "%BACK%\state.txt" || exit /b 1
echo Restored previous test source. Installed game unchanged.
exit /b 0
