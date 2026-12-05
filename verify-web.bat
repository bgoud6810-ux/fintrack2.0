@echo off
setlocal EnableExtensions
title FinTrack - Live Web Registration Verification
echo ==================================================
echo   FinTrack Live Web Registration Verification
echo ==================================================
echo.
echo This launcher prompts for the MySQL password with masked input.
echo The password is never written to disk or printed.
echo.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0verify-web.ps1"
set "RC=%ERRORLEVEL%"
echo.
echo Exit code: %RC%
if not "%RC%"=="0" (
  echo.
  echo Verification did not pass. Review WEB_REGISTRATION_REPORT.txt for safe details.
)
pause
endlocal & exit /b %RC%
