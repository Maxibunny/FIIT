@echo off
setlocal
set "APP_HOME=%~dp0"
set "WRAPPER=%APP_HOME%gradle\wrapper\gradle-wrapper.jar"
if not exist "%WRAPPER%" (
  echo Downloading official Gradle 8.13 wrapper and verifying SHA-256...
  powershell -NoProfile -ExecutionPolicy Bypass -Command "$ErrorActionPreference='Stop'; $u='https://services.gradle.org/distributions/gradle-8.13-wrapper.jar'; $p='%WRAPPER%'; Invoke-WebRequest -Uri $u -OutFile $p; $expected=(Invoke-WebRequest -Uri ($u+'.sha256')).Content.Trim().ToLowerInvariant(); $actual=(Get-FileHash -Path $p -Algorithm SHA256).Hash.ToLowerInvariant(); if ($expected -ne $actual) { Remove-Item $p -ErrorAction SilentlyContinue; throw 'SHA256 mismatch' }"
  if errorlevel 1 exit /b 1
)
java -classpath "%WRAPPER%" org.gradle.wrapper.GradleWrapperMain %*
exit /b %ERRORLEVEL%
