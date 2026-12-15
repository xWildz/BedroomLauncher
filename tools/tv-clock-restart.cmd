@echo off
rem Like tv-clock.cmd, but restarts the TV if its clock is still wrong. Log: tv-clock-log.txt
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0tv-clock.ps1" -Reboot %*
pause
