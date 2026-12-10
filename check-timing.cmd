@echo off
setlocal
cd /d "%~dp0"
if not exist out mkdir out
javac -encoding UTF-8 -d out code\burn\*.java tests\burn\*.java
if errorlevel 1 exit /b 1
copy /Y code\burn\*.png out\burn\ >nul
if errorlevel 1 exit /b 1
java -Xmx2g -cp out burn.ResponseTimeCheck Burn.burn %*
exit /b %errorlevel%
