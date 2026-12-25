@echo off
cd /d "%~dp0"
echo Instaliram potrebne pakete...
python -m pip install -r requirements.txt
if not exist token.txt (
  echo.
  echo GRESKA: nema token.txt!
  echo Otvori token.txt i zalijepi token svog Discord bota, pa pokreni ponovno.
  pause
  exit /b 1
)
echo.
echo Pokrecem kviz bota...
python bot.py
pause
