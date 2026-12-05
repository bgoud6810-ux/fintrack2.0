@echo off
title FinTrack - Modern Java Fintech Application
echo Starting FinTrack desktop...
echo.

REM Database credentials are read from the process environment:
REM   FINTRACK_DB_USER, FINTRACK_DB_PASSWORD, FINTRACK_DB_URL
REM Never hardcode passwords here. See .env.example for the full template.
REM
REM With FINTRACK_DB_PASSWORD set, Create Account persists to MySQL and the
REM web application (start-web.bat) can sign in with the same credentials.
REM Without credentials, the desktop demo registers and signs in entirely
REM in memory so every desktop screen keeps working.

if not defined FINTRACK_DB_PASSWORD (
  echo NOTE: FINTRACK_DB_PASSWORD is not set - using the in-memory demo store.
  echo       To use MySQL persistence, run start-web.bat or verify-p1.bat,
  echo       or set the FINTRACK_DB_* variables described in README.md.
  echo.
)

if not exist "bin\fintrack\Main.class" (
  echo Compiling FinTrack desktop...
  powershell -NoProfile -Command "$s = Get-ChildItem -Path src -Recurse -Filter *.java | ForEach-Object { '\"' + ($_.FullName -replace '\\','/') + '\"' }; $t = Join-Path $env:TEMP 'fintrack-run-src.txt'; $s | Set-Content -Encoding ascii $t; & 'C:\Program Files\Java\jdk-26.0.2\bin\javac.exe' -encoding UTF-8 -cp 'lib\mysql-connector-j-9.7.0.jar' -d bin ('@' + $t)"
  echo.
)

"C:\Program Files\Java\jdk-26.0.2\bin\java.exe" -cp "bin;lib\mysql-connector-j-9.7.0.jar" fintrack.Main
pause
