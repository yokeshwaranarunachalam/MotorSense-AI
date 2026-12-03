@echo off
setlocal enabledelayedexpansion

cd /d "%~dp0"

if "%~1"=="" (
    echo =================================================================
    echo MOTORSENSE AI - Application Launcher
    echo =================================================================
    echo Usage: run.bat ^<ClassName^> [args...]
    echo.
    echo Available Classes (simple or full package name):
    echo   RmiServer     (or motorsense.RmiServer)    [--memory]
    echo   Gateway       (or motorsense.Gateway)
    echo   Dashboard     (or motorsense.Dashboard)    [--check]
    echo   FakeSender    (or motorsense.FakeSender)
    echo.
    echo Examples:
    echo   run.bat RmiServer --memory
    echo   run.bat RmiServer
    echo   run.bat Gateway
    echo   run.bat Dashboard
    echo   run.bat Dashboard --check
    echo   run.bat FakeSender
    echo =================================================================
    exit /b 1
)

if not exist out mkdir out
javac -encoding UTF-8 -cp "lib/*" -d out src\motorsense\*.java src\motorsense\ds\*.java src\motorsense\ui\*.java
if errorlevel 1 exit /b %errorlevel%

set RAW_CLASS=%~1
shift

rem Prepend motorsense. package if not specified
echo %RAW_CLASS% | findstr /b /i "motorsense." >nul
if errorlevel 1 (
    set MAIN_CLASS=motorsense.%RAW_CLASS%
) else (
    set MAIN_CLASS=%RAW_CLASS%
)

set ARGS=
:loop
if "%~1"=="" goto run
set ARGS=!ARGS! %1
shift
goto loop

:run
java -cp "out;lib/*" %MAIN_CLASS% %ARGS%
