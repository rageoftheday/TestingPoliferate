@echo off
setlocal EnableExtensions
rem Read-only Phase 2 source archive integrity verification.
rem Does NOT modify D:\Proliferate or install any source files.
cd /d "%~dp0"
where py >nul 2>nul
if %errorlevel%==0 (
  py -3 verify_archives.py --source both --report phase2-integrity-results.json
) else (
  where python >nul 2>nul
  if errorlevel 1 (
    echo ERROR: Python 3.10+ is required.
    exit /b 2
  )
  python verify_archives.py --source both --report phase2-integrity-results.json
)
set "rc=%errorlevel%"
if not "%rc%"=="0" (
  echo FAIL: Source archive verification did not pass. See phase2-integrity-results.json
  exit /b %rc%
)
echo PASS: All manifest entries verified. This does NOT certify builds or gameplay.
exit /b 0
