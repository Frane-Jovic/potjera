@echo off
chcp 65001 >nul
cd /d "%~dp0"
echo Pokrecem server za preuzimanje Potjera.apk na mobitel...
echo.
python apk_server.py
pause
