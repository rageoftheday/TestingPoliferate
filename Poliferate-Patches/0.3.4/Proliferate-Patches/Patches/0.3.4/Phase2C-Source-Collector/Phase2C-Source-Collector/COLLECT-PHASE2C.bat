@echo off
setlocal EnableExtensions DisableDelayedExpansion
set "ROOT=%~1"
if "%ROOT%"=="" set "ROOT=D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main"
if not exist "%ROOT%\engine\forge\forge-game\src\main\java\forge\game\combat" (
 echo ERROR: Cannot locate Forge combat source at "%ROOT%".
 exit /b 2
)
set "OUT=%~dp0Phase2C-Source"
if exist "%OUT%" (
 echo ERROR: "%OUT%" already exists. Rename it first to preserve previous collection.
 exit /b 3
)
mkdir "%OUT%" || exit /b 4
mkdir "%OUT%\combat"
mkdir "%OUT%\ai"
mkdir "%OUT%\gui"
mkdir "%OUT%\desktop"
mkdir "%OUT%\tests"
for %%F in ("%ROOT%\engine\forge\forge-game\src\main\java\forge\game\combat\*.java") do copy /Y "%%~fF" "%OUT%\combat\" >nul
for %%F in ("%ROOT%\engine\forge\forge-ai\src\main\java\forge\ai\*Combat*.java") do copy /Y "%%~fF" "%OUT%\ai\" >nul
if exist "%ROOT%\engine\forge\forge-ai\src\main\java\forge\ai\AiBlockController.java" copy /Y "%ROOT%\engine\forge\forge-ai\src\main\java\forge\ai\AiBlockController.java" "%OUT%\ai\" >nul
for /R "%ROOT%\engine\forge\forge-gui\src\main\java" %%F in (*Assign*Damage*.java *CombatDamage*.java) do copy /Y "%%~fF" "%OUT%\gui\" >nul
for /R "%ROOT%\engine\forge\forge-gui-desktop\src\main\java" %%F in (*Assign*Damage*.java *CombatDamage*.java) do copy /Y "%%~fF" "%OUT%\desktop\" >nul
if exist "%ROOT%\engine\forge\forge-gui-desktop\src\test\java\forge\ai\blocking\BasicBlockTests.java" copy /Y "%ROOT%\engine\forge\forge-gui-desktop\src\test\java\forge\ai\blocking\BasicBlockTests.java" "%OUT%\tests\" >nul
powershell.exe -NoProfile -ExecutionPolicy Bypass -Command "Compress-Archive -LiteralPath '%OUT%' -DestinationPath '%~dp0Phase2C-Source.zip' -ErrorAction Stop"
if errorlevel 1 (echo ERROR: ZIP creation failed.& exit /b 5)
echo Created: "%~dp0Phase2C-Source.zip"
echo No development source files or game installation were changed.
exit /b 0
