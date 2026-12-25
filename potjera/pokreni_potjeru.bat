@echo off
cd /d "%~dp0"
chcp 65001 >nul
title Potjera - server
echo Provjeravam potrebne pakete (samo prvi put)...
python -m pip install -r requirements.txt --quiet
echo.
python server.py
pause
