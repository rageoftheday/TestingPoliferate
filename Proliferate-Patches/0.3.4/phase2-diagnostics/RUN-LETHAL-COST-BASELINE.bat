@echo off
setlocal EnableExtensions EnableDelayedExpansion
set "ROOT=%~1"
if "%ROOT%"=="" goto usage
if not exist "%ROOT%\bridge\Launcher.java" (echo ERROR: Invalid source root & exit /b 2)
where java >nul 2>&1 || (echo ERROR: Java JDK 17+ required & exit /b 2)
set "OUT=%ROOT%\phase2-diagnostics"
if not exist "%OUT%" mkdir "%OUT%" || exit /b 2
pushd "%ROOT%" || exit /b 2
echo Running lethalDoubtCost three times. No source files will be changed.
for %%N in (1 2 3) do (
 echo === Run %%N ===
 java bridge\Launcher.java test lethalDoubtCost >"%OUT%\lethalDoubtCost-%%N.log" 2>&1
 echo Exit code: !errorlevel!
 findstr /I /C:"both questions for one view" /C:"FAILED TESTS:" /C:"LIVE TEST" "%OUT%\lethalDoubtCost-%%N.log"
)
popd
echo Logs saved to "%OUT%"
exit /b 0
:usage
echo Usage: %~nx0 "D:\path\to\Proliferate-main"
exit /b 2
