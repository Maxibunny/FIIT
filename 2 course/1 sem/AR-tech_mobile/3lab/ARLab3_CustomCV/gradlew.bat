@echo off
setlocal
set "ROOT=%~dp0"
set "DIST=gradle-8.13-bin.zip"
set "URL=https://services.gradle.org/distributions/%DIST%"
set "CACHE=%USERPROFILE%\.gradle\manual-wrapper\8.13"
set "ZIP=%CACHE%\%DIST%"
set "GRADLE=%CACHE%\gradle-8.13\bin\gradle.bat"
if not exist "%GRADLE%" (
  if not exist "%CACHE%" mkdir "%CACHE%"
  echo Downloading Gradle 8.13...
  powershell -NoProfile -ExecutionPolicy Bypass -Command "$ProgressPreference='SilentlyContinue'; Invoke-WebRequest -Uri '%URL%' -OutFile '%ZIP%'"
  if errorlevel 1 exit /b 1
  powershell -NoProfile -ExecutionPolicy Bypass -Command "Expand-Archive -Path '%ZIP%' -DestinationPath '%CACHE%' -Force"
  if errorlevel 1 exit /b 1
)
call "%GRADLE%" -p "%ROOT%" %*
endlocal
