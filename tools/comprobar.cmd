@echo off
rem Atajo de tools\compilar.ps1 (no hace falta cambiar la política de ejecución de PowerShell).
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0compilar.ps1" -Accion Verificar %*
exit /b %errorlevel%
