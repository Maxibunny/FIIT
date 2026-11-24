@echo off
setlocal
cd /d "%~dp0"
if not exist "gradle\wrapper\gradle-wrapper.jar" (
  echo [1/2] Installing verified Gradle Wrapper...
  call "%~dp0SETUP_WRAPPER_WINDOWS.bat"
  if errorlevel 1 exit /b 1
)
echo [2/2] Building APK with Android Gradle Plugin...
call "%~dp0gradlew.bat" :app:assembleDebug --stacktrace
if errorlevel 1 (
  echo ERROR. See the first e: file:/// line above.
  pause
  exit /b 1
)
echo Build complete: app\build\outputs\apk\debug\app-debug.apk
pause
