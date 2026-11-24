@echo off
setlocal
cd /d "%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\bootstrap_wrapper.ps1"
if errorlevel 1 (
  echo Cannot download verified official Gradle 8.9 Wrapper JAR.
  pause
  exit /b 1
)
echo Gradle 8.9 Wrapper JAR verified. Open project in Android Studio now.
pause
