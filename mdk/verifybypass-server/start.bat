@echo off
setlocal

cd /d "%~dp0"

set "JDK17=C:\Program Files\Java\jdk-17"
set "JAVA_EXE=%JDK17%\bin\java.exe"

if not exist "%JAVA_EXE%" (
    echo [ERROR] JDK 17 not found at: %JDK17%
    echo Please install JDK 17 or set the correct path in this script.
    pause
    exit /b 1
)

if not exist "target\verifybypass-server-1.0.0.jar" (
    echo [ERROR] JAR not found: target\verifybypass-server-1.0.0.jar
    echo Please run 'mvn package' first.
    pause
    exit /b 1
)

echo [VerifyBypass Server]
echo Port: 8088
echo Java: %JAVA_EXE%
echo ========================================

"%JAVA_EXE%" -jar target\verifybypass-server-1.0.0.jar --server.port=8088

pause
