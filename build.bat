@echo off
setlocal
cd /d "%~dp0"
if not exist out mkdir out

javac -encoding UTF-8 -d out ^
  Main.java ^
  src\common\*.java ^
  src\auth\*.java ^
  src\sensor\*.java ^
  src\edge\*.java ^
  src\compute\*.java ^
  src\storage\*.java ^
  src\dashboard\*.java ^
  src\sim\*.java

if errorlevel 1 (
  echo Falha na compilacao.
  exit /b 1
)
echo Compilacao concluida com sucesso.
exit /b 0
