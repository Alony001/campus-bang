@echo off
chcp 65001 >nul
title Campus-Bang 8080
set "JAVA_HOME=D:\dev\jdk21\jdk-21.0.13.1+2"
cd /d "%~dp0campus-bang"
if errorlevel 1 exit /b 1
set "Path=%JAVA_HOME%\bin;D:\dev\maven\apache-maven-3.9.16\bin;%Path%"

echo [INFO] Building current source and running tests...
call mvn -B package
if errorlevel 1 (
  echo [ERROR] Build or tests failed. The old jar will NOT be started.
  pause
  exit /b 1
)

echo.
echo Opening http://localhost:8080
echo Keep this window open. Close it to stop the app.
echo.
"%JAVA_HOME%\bin\java.exe" -jar "target\campus-bang.jar"
pause
