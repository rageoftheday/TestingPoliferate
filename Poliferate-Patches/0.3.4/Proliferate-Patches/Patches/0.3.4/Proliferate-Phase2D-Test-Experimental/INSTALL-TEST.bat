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
if not exist "%ROOT%\pom.xml" exit /b 1
if not exist "%SRC%" exit /b 1
echo Target: %DEST%
exit /b 0
:APPLY
call "%~f0" DRY-RUN || exit /b 1
if exist "%BACK%\state.txt" (echo Already applied. Roll back first. & exit /b 1)
if not exist "%BACK%" mkdir "%BACK%"
if exist "%DEST%" (
copy /y "%DEST%" "%BACK%\original.java" >nul || exit /b 1
echo yes>"%BACK%\state.txt"
) else (
echo no>"%BACK%\state.txt"
)
copy /y "%SRC%" "%DEST%" >nul || exit /b 1
echo Applied test source.
exit /b 0
:TEST
if not exist "%DEST%" exit /b 1
pushd "%ROOT%" || exit /b 1
call mvn -pl forge-gui-desktop -am "-Dtest=Phase2DThreatClassifierTest" "-Dsurefire.failIfNoSpecifiedTests=false" test
set "RC=%ERRORLEVEL%"
popd
exit /b %RC%
:ROLLBACK
if not exist "%BACK%\state.txt" exit /b 1
set /p HAD=<"%BACK%\state.txt"
if /I "%HAD%"=="yes" (
if not exist "%BACK%\original.java" exit /b 1
copy /y "%BACK%\original.java" "%DEST%" >nul || exit /b 1
del "%BACK%\original.java"
) else (
if exist "%DEST%" del "%DEST%"
)
del "%BACK%\state.txt"
echo Rolled back.
exit /b 0
