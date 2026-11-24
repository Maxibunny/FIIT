@echo off
setlocal
cd /d "%~dp0"
echo [1/3] Removing project build caches...
if exist .gradle rmdir /s /q .gradle
if exist build rmdir /s /q build
if exist app\build rmdir /s /q app\build
echo [2/3] Checking active sources...
call gradlew.bat :app:verifyCleanSources
if errorlevel 1 goto :fail
echo [3/3] Building debug APK...
call gradlew.bat :app:assembleDebug
if errorlevel 1 goto :fail
echo.
echo BUILD SUCCESS. APK: app\build\outputs\apk\debug\app-debug.apk
pause
exit /b 0
:fail
echo.
echo BUILD FAILED. Copy the first error block from this window.
pause
exit /b 1
