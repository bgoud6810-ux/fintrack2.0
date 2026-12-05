@echo off
setlocal EnableExtensions
title FinTrack - P1 Live MySQL Verification
echo ==================================================
echo   FinTrack P1 Live MySQL Verification
echo ==================================================
echo.
echo This launcher prompts for the MySQL password with masked input.
echo The password is never written to disk or printed.
echo.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0verify-p1.ps1"
set "RC=%ERRORLEVEL%"
echo.
echo Exit code: %RC%
if not "%RC%"=="0" (
  echo.
  echo Verification did not pass. Review P1_LIVE_REPORT.txt for safe details.
)
pause
endlocal & exit /b %RC%
