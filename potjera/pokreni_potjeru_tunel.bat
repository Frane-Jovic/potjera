@echo off
cd /d "%~dp0"
chcp 65001 >nul
title Potjera - server + javni tunel (igra preko interneta)
set POTJERA_TUNEL=1
echo Provjeravam potrebne pakete (samo prvi put)...
python -m pip install -r requirements.txt --quiet
echo.
echo Za igru preko interneta treba "cloudflared" u PATH-u (besplatan Cloudflare tunel).
echo Ako ga nemas: https://developers.cloudflare.com/cloudflare-one/connections/connect-networks/downloads/
echo.
python server.py
pause
