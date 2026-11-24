@echo off
setlocal
cd /d "%~dp0"
where python >nul 2>&1
if errorlevel 1 (
  echo Python not found. Skipping independent static/SQLite check.
) else (
  python tools\validate_lab5_v16.py
  if errorlevel 1 exit /b 1
)
if not exist gradle\wrapper\gradle-wrapper.jar (
  echo Gradle Wrapper JAR missing. Run SETUP_WRAPPER_WINDOWS.bat before building.
  exit /b 2
)
call gradlew.bat :app:assembleDebug
exit /b %errorlevel%
