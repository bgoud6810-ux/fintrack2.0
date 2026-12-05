@echo off
title FinTrack - Full Banking Live Verification
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0verify-full.ps1"
if errorlevel 1 pause
