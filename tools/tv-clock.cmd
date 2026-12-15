@echo off
rem Checks the TV clock against this PC and makes the TV set its time from the internet again. Log: tv-clock-log.txt
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0tv-clock.ps1" %*
pause
