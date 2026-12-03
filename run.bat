@echo off
rem Starts Heavy MACH: Defense on Windows.
rem Needs Java 11 or newer: https://adoptium.net
rem Usage: double-click this file.

setlocal
cd /d "%~dp0"

where java >nul 2>nul
if errorlevel 1 (
    echo Java was not found. Install Java 11 or newer from https://adoptium.net and try again.
    pause
    exit /b 1
)

rem Use the JAR next to this script (downloaded build) or the one built locally.
set "JAR="
if exist "hm-defense.jar" set "JAR=hm-defense.jar"
if not defined JAR (
    for %%f in ("desktop\build\libs\desktop-*.jar") do set "JAR=%%~f"
)

if not defined JAR (
    echo Could not find the game. Put hm-defense.jar next to this script,
    echo or build it first with: gradlew.bat :desktop:dist
    pause
    exit /b 1
)

java -jar "%JAR%"
if errorlevel 1 pause
