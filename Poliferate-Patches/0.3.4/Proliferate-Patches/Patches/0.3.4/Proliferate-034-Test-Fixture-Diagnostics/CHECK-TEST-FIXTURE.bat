@echo off
setlocal EnableExtensions
cd /d "%~dp0"
echo Proliferate 0.3.4 - test fixture diagnostic (READ ONLY)
echo.
set "ROOT=%~1"
if not defined ROOT set "ROOT=%CD%"
if not exist "%ROOT%\bridge\Launcher.java" (
 echo ERROR: Source root not found. Drag this BAT into your Proliferate-main folder or run:
 echo CHECK-TEST-FIXTURE.bat "D:\Poliferate-Patches\0.3.4\...\Proliferate-main"
 exit /b 2
)
echo Source root: %ROOT%
echo.
if exist "%ROOT%\my-decks\firesong-v6b.txt" (echo PASS: fixture exists at source root) else (echo MISSING: source-root my-decks\firesong-v6b.txt)
if exist "%ROOT%\bridge\my-decks\firesong-v6b.txt" (echo FOUND: fixture exists under bridge\my-decks) else (echo MISSING: bridge\my-decks\firesong-v6b.txt)
echo.
echo Searching the 0.3.4 workspace for the exact file (read only)...
where /r "D:\Poliferate-Patches\0.3.4" firesong-v6b.txt 2>nul
if errorlevel 1 echo Not found in the workspace.
echo.
echo No files were changed. Do not substitute an unrelated deck for this test fixture.
pause
