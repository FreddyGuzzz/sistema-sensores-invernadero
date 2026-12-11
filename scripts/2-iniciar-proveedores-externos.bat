@echo off
chcp 65001 >nul
cd /d "%~dp0.."
title 2 - Proveedores Externos Seguros (SMTPS :2525 y Push HTTPS :9443)
java -Dfile.encoding=UTF-8 -cp "simuladores-externos\target\classes;simuladores-externos\target\lib\*" mx.itson.invernaderos.simuladores.SimuladorProveedoresMain 2525 9443
pause
