@echo off
chcp 65001 >nul
cd /d "%~dp0.."
title 6 - Sistema Externo BI Seguro (HTTPS :8443 + X-API-Key)
java -Dfile.encoding=UTF-8 -cp "simuladores-externos\target\classes;simuladores-externos\target\lib\*" mx.itson.invernaderos.simuladores.SimuladorSistemaBiMain https://localhost:8443 8
pause
