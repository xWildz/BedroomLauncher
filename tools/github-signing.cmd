@echo off
rem One-time setup so the phone app can update itself from GitHub (see README, "Builds on GitHub").
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0github-signing.ps1"
pause
