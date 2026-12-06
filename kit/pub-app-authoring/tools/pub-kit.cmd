@echo off
rem Runs pub-kit, the PUB app checker and packer. Needs Java 17 or newer.
java -jar "%~dp0pub-kit.jar" %*
exit /b %ERRORLEVEL%
