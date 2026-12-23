@echo off
setlocal
if "%~1"=="" (
  echo Usage: CHECK-AI-CATALOG.bat "D:\Poliferate-Patches\0.3.4\Proliferate-0.3.4-windows.zip"
  echo Read-only. No installation or game files will be modified.
  exit /b 2
)
where py >nul 2>nul
if errorlevel 1 goto python
py -3 "%~dp0catalog_audit.py" %*
exit /b %errorlevel%
:python
python "%~dp0catalog_audit.py" %*
exit /b %errorlevel%
