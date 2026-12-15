@echo off
rem Installs the TV app GitHub built from main (latest release) and puts the phone APK in releases\github\. No build needed. Log: update-log.txt
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0update.ps1" -FromGitHub %*
