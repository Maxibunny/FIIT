@echo off
setlocal
cd /d "%~dp0.."
where py >nul 2>nul
if not errorlevel 1 (
  py -3 tools\install_kenney_grass.py
) else (
  python tools\install_kenney_grass.py
)
if errorlevel 1 (
  echo Не удалось получить Kenney-модель. Локальная grass.obj осталась в проекте.
  pause
  exit /b 1
)
pause
