@echo off
rem Runs pub-kit, the PUB app checker and packer. Needs Java 17 or newer: JAVA_HOME if it is set, else java on the PATH.
setlocal
set "PUB_JAVA=java"
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "PUB_JAVA=%JAVA_HOME%\bin\java.exe"
if not "%PUB_JAVA%"=="java" goto run
where java >nul 2>nul
if errorlevel 1 goto nojava
:run
"%PUB_JAVA%" -jar "%~dp0pub-kit.jar" %*
exit /b %ERRORLEVEL%
:nojava
echo pub-kit needs Java 17 or newer and found none. Install a JDK, open a new terminal and run this again. 1>&2
exit /b 2
