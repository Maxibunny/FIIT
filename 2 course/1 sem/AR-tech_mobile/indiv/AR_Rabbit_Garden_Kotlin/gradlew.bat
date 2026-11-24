@echo off
setlocal
set "APP_HOME=%~dp0"
set "WRAPPER_JAR=%APP_HOME%gradle\wrapper\gradle-wrapper.jar"
rem The official Gradle 8.9 wrapper binary is downloaded and SHA-256 checked once.
if not exist "%WRAPPER_JAR%" (
    powershell.exe -NoProfile -NonInteractive -ExecutionPolicy Bypass -File "%APP_HOME%tools\bootstrap_wrapper.ps1"
    if errorlevel 1 (
        echo ERROR: Could not bootstrap the Gradle wrapper.
        exit /b 1
    )
)
rem Verify the JAR on every launch, including cached/existing ones.
powershell.exe -NoProfile -NonInteractive -ExecutionPolicy Bypass -File "%APP_HOME%tools\bootstrap_wrapper.ps1"
if errorlevel 1 exit /b 1
rem Prefer JAVA_HOME. Without it, use Android Studio's bundled JBR if available.
set "JAVA_EXE=java.exe"
if exist "%ProgramFiles%\Android\Android Studio\jbr\bin\java.exe" set "JAVA_EXE=%ProgramFiles%\Android\Android Studio\jbr\bin\java.exe"
if exist "%LOCALAPPDATA%\Programs\Android Studio\jbr\bin\java.exe" set "JAVA_EXE=%LOCALAPPDATA%\Programs\Android Studio\jbr\bin\java.exe"
if defined JAVA_HOME set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"
"%JAVA_EXE%" -classpath "%WRAPPER_JAR%" org.gradle.wrapper.GradleWrapperMain %*
exit /b %ERRORLEVEL%
