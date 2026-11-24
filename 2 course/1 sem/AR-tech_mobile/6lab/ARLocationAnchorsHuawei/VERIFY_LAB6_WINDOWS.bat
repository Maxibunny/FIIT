@echo off
setlocal
cd /d "%~dp0"
where python >nul 2>&1
if errorlevel 1 (
  echo ERROR: Install Python 3 to run LAB6 checks.
  exit /b 1
)
python tools\verify_lab6.py
if errorlevel 1 exit /b 1
call gradlew.bat :app:assembleDebug
if errorlevel 1 (
  echo ERROR: Android build failed. Check SDK 35, JDK 17 and Gradle Sync.
  exit /b 1
)
echo LAB6 APK: app\build\outputs\apk\debug\app-debug.apk
exit /b 0
