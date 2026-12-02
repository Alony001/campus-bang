@echo off
chcp 65001 >nul
title Campus-Bang PostgreSQL 16
set "PGBIN=D:\dev\pgsql\pgsql\bin"
set "PGDATA=D:\dev\pgdata"

if not exist "%PGDATA%\PG_VERSION" (
  echo [ERROR] data directory not found: %PGDATA%
  pause
  exit /b 1
)

echo Starting PostgreSQL on 127.0.0.1:5432 ...
echo Keep this window open. Close it to stop the database.
echo.
"%PGBIN%\postgres.exe" -D "%PGDATA%" -p 5432
pause
