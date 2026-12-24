@echo off
setlocal EnableExtensions DisableDelayedExpansion
rem Read-only verification of archived Phase 2 patches.
rem Usage: VERIFY-PHASE2.bat "D:\Poliferate-Patches\0.3.4\...\Proliferate-main"
set "ROOT=%~1"
if "%ROOT%"=="" (
  echo Usage: %~nx0 "FULL_PATH_TO_PROLIFERATE_SOURCE_ROOT"
  exit /b 2
)
if not exist "%ROOT%\engine\forge\pom.xml" (
  echo ERROR: Expected source checkout with engine\forge\pom.xml
  exit /b 2
)
where git >nul 2>&1
if errorlevel 1 (
  echo ERROR: git.exe required for git apply --check.
  exit /b 2
)
set "PATCHDIR=%~dp0"
echo Checking Phase 2A against source checkout...
git -C "%ROOT%" apply --check "%PATCHDIR%BasicBlockTests-Phase2A.patch"
if errorlevel 1 (
  echo Phase 2A does NOT cleanly apply. It may already be applied or the patch may not match.
  echo No files were changed.
  exit /b 1
)
echo Phase 2A check passed against the current source.
echo Phase 2B is sequential and requires Phase 2A applied to a disposable source checkout.
echo Experimental AI patch is NOT automatically applied.
echo No files were changed.
exit /b 0
