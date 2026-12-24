@echo off
setlocal EnableExtensions
rem Reconstruct all 185 Forge source files from GitHub desktop-backup.
rem Does not modify installed Proliferate or any existing checkout.
cd /d "%~dp0"
where py >nul 2>nul
if %errorlevel%==0 (
  py -3 reconstruct_forge_overlay.py --output "%~dp0phase2-verified-forge-overlay" %*
) else (
  where python >nul 2>nul
  if errorlevel 1 (
    echo ERROR: Python 3.10+ is required.
    exit /b 2
  )
  python reconstruct_forge_overlay.py --output "%~dp0phase2-verified-forge-overlay" %*
)
if errorlevel 1 (
  echo ERROR: At least one source file failed verification.
  exit /b 1
)
echo PASS: Source reconstruction complete; build and regression still required.
exit /b 0
