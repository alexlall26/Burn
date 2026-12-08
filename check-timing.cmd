@echo off
setlocal
cd /d "%~dp0"
if not exist out mkdir out
javac -d out src\burn\*.java test\burn\*.java
if errorlevel 1 exit /b 1
java -Xmx2g -cp out burn.ResponseTimeCheck Burn.burn %*
exit /b %errorlevel%
