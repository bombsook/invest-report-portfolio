@echo off
setlocal
chcp 65001 >nul
cd /d "%~dp0"
set "JDK=D:\InvestReportTools\jdk21.0.13_1\bin"
if not exist "%JDK%\javac.exe" set "JDK=%JAVA_HOME%\bin"
if not exist "%JDK%\javac.exe" (
  echo JDK 21 required. Check JAVA_HOME.
  pause
  exit /b 1
)
if not exist build\classes mkdir build\classes
"%JDK%\javac.exe" -encoding UTF-8 -d build\classes backend\src\main\java\invest\*.java backend\src\test\java\invest\*.java
if errorlevel 1 (
  pause
  exit /b 1
)
if "%~1"=="test" (
  "%JDK%\java.exe" -Dstdout.encoding=UTF-8 -cp build\classes invest.CalculatorTest
) else (
  "%JDK%\java.exe" -Dstdout.encoding=UTF-8 -cp build\classes invest.Demo
)
exit /b %errorlevel%
