@echo off
set JAVA_HOME=C:\Users\ASUS\Desktop\religion app\jdk21\jdk-21.0.4+7
cd /d "%~dp0"
node build.js
call npx cap copy android
cd /d "%~dp0android"
call gradlew.bat bundleRelease
if %ERRORLEVEL% EQU 0 (
    copy /Y "app\build\outputs\bundle\release\app-release.aab" "%~dp0app-release.aab"
    echo.
    echo =======================================================
    echo Release AAB successfully copied to root folder:
    echo %~dp0app-release.aab
    echo =======================================================
)
