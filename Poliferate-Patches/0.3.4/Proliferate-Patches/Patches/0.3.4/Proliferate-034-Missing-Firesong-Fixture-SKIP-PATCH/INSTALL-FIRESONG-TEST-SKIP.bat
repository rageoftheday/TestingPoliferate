@echo off
setlocal EnableExtensions DisableDelayedExpansion
set "MODE=%~1"
set "ROOT=%~2"
if "%MODE%"=="" goto usage
if "%ROOT%"=="" goto usage
if /I not "%MODE%"=="DRY-RUN" if /I not "%MODE%"=="APPLY" if /I not "%MODE%"=="ROLLBACK" goto usage
set "TARGET=%ROOT%\bridge\test\mtgar\bridge\LiveTests.java"
set "BACKUP=%ROOT%\firesong-test-skip-backup\LiveTests.java"
set "PATCH=%~dp0files\bridge\test\mtgar\bridge\LiveTests.java"
if not exist "%TARGET%" (echo ERROR: Source file not found: "%TARGET%" & exit /b 2)
if /I "%MODE%"=="ROLLBACK" goto rollback
if not exist "%PATCH%" (echo ERROR: Patch payload missing & exit /b 2)
call :hash "%TARGET%" TARGETHASH
if errorlevel 1 exit /b 2
if /I "%TARGETHASH%"=="44d204319713beae23c072cdab8314018f0132e5b490a0de3e898ca7843bb3a4" (echo Already applied. & exit /b 0)
if /I not "%TARGETHASH%"=="aa218d4451afea9cbe2bba9f89b84b5d283be8c66aca0a839afd6212a9114c97" (echo ERROR: Source differs from packaged baseline. No changes made. & exit /b 3)
if /I "%MODE%"=="DRY-RUN" (echo DRY-RUN OK: compatible source. APPLY will back up then replace test runner. & exit /b 0)
if exist "%BACKUP%" (echo ERROR: Existing backup found. Resolve before applying. & exit /b 3)
mkdir "%ROOT%\firesong-test-skip-backup" || exit /b 2
copy /Y "%TARGET%" "%BACKUP%" >nul || exit /b 2
copy /Y "%PATCH%" "%TARGET%" >nul || (echo ERROR: Copy failed. Restore from "%BACKUP%" & exit /b 2)
call :hash "%TARGET%" TARGETHASH
if /I not "%TARGETHASH%"=="44d204319713beae23c072cdab8314018f0132e5b490a0de3e898ca7843bb3a4" (echo ERROR: Installed hash mismatch. Restore backup. & exit /b 3)
echo APPLY OK: test-only patch installed. Backup: "%BACKUP%"
exit /b 0
:rollback
if not exist "%BACKUP%" (echo ERROR: Backup not found. & exit /b 2)
call :hash "%TARGET%" TARGETHASH
if /I not "%TARGETHASH%"=="44d204319713beae23c072cdab8314018f0132e5b490a0de3e898ca7843bb3a4" (echo ERROR: Target has changed since patch. Refusing rollback. & exit /b 3)
copy /Y "%BACKUP%" "%TARGET%" >nul || exit /b 2
call :hash "%TARGET%" TARGETHASH
if /I not "%TARGETHASH%"=="aa218d4451afea9cbe2bba9f89b84b5d283be8c66aca0a839afd6212a9114c97" (echo ERROR: Restored file hash mismatch. & exit /b 3)
echo ROLLBACK OK. Original test runner restored.
exit /b 0
:hash
set "%~2="
for /f "usebackq delims=" %%H in (`powershell -NoProfile -Command "(Get-FileHash -LiteralPath %~1 -Algorithm SHA256).Hash.ToLowerInvariant()"`) do if not defined %~2 set "%~2=%%H"
if not defined %~2 (echo ERROR: Could not compute SHA256 & exit /b 2)
exit /b 0
:usage
echo Usage: %~nx0 DRY-RUN^|APPLY^|ROLLBACK "FULL_SOURCE_ROOT"
exit /b 1
