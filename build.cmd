@echo off
setlocal
set "ROOT=%~dp0"
set "TOOL=%ROOT%..\.toolchain"
set "JAVA_HOME=%TOOL%\jdk"
set "ANDROID_HOME=%TOOL%\sdk"
set "GRADLE_USER_HOME=%TOOL%\gradle-home"
if not exist "%TOOL%\tmp" mkdir "%TOOL%\tmp"
set "TEMP=%TOOL%\tmp"
set "TMP=%TOOL%\tmp"
set "TASKS=%*"
if "%TASKS%"=="" set "TASKS=assembleDebug"
call "%TOOL%\gradle-8.9\bin\gradle.bat" -p "%ROOT%." --console=plain %TASKS%
endlocal & exit /b %ERRORLEVEL%
