@echo off
setlocal
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0COLLECT-PHASE2C-CONTROLLERS.ps1"
if errorlevel 1 (echo Collection failed. & exit /b 1)
