@echo off
setlocal EnableDelayedExpansion
title AI Code Explainer - installer

set "PLUGIN_NAME=AICodeExplainer"
set "SRC=%~dp0"
set "TARGET_ROOT=%APPDATA%\JetBrains"

if not exist "%SRC%lib\*.jar" (
    echo [ERROR] Plugin jar not found in "%SRC%lib".
    echo Extract the archive first and run install.bat from that folder.
    pause
    exit /b 1
)

echo ============================================
echo  AI Code Explainer - installer
echo ============================================
echo.
echo Close your JetBrains IDE before continuing.
echo.

tasklist /FI "IMAGENAME eq pycharm64.exe" 2>nul | find /I "pycharm64.exe" >nul
if not errorlevel 1 (
    echo PyCharm is running. Close it, then press any key.
    pause >nul
)

set "INSTALLED="

if not "%~1"=="" (
    call :install_one "%TARGET_ROOT%\%~1"
    goto :done
)

for /d %%D in ("%TARGET_ROOT%\*") do (
    set "NAME=%%~nxD"
    echo !NAME! | findstr /I /C:"PyCharm" /C:"IntelliJ" /C:"IDEA" /C:"WebStorm" /C:"PhpStorm" /C:"GoLand" /C:"RubyMine" /C:"CLion" /C:"Rider" /C:"DataGrip" /C:"Aqua" /C:"RustRover" >nul
    if not errorlevel 1 (
        call :install_one "%%D"
    )
)

:done
if not defined INSTALLED (
    echo.
    echo [ERROR] No supported JetBrains IDE settings folder found in:
    echo   %TARGET_ROOT%
    echo Start the IDE once, then run this script again, or pass the folder name:
    echo   install.bat PyCharmCE2025.2
    pause
    exit /b 1
)
echo.
echo Done. Restart the IDE, then open:
echo   Settings ^> Tools ^> AI Code Explainer
pause
exit /b 0

:install_one
set "CONFIG=%~1"
if not exist "%CONFIG%" (
    echo [skip] not found: %CONFIG%
    exit /b 0
)
if not exist "%CONFIG%\plugins" mkdir "%CONFIG%\plugins" >nul 2>&1
echo Installing into: %CONFIG%
xcopy /E /I /Y "%SRC%lib" "%CONFIG%\plugins\%PLUGIN_NAME%\lib" >nul
if errorlevel 1 (
    echo [ERROR] Copy failed. Is the IDE still running?
    exit /b 1
)
set "INSTALLED=%CONFIG%"
exit /b 0
