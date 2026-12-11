@echo off
chcp 65001 >nul
cd /d "%~dp0.."
title 5 - Gateway TCP/TLS Seguro (3 Marcas + HMAC -> TLS :5000)
java -Dfile.encoding=UTF-8 -cp "simuladores-externos\target\classes;simuladores-externos\target\lib\*" mx.itson.invernaderos.simuladores.SimuladorGatewayTcpMain localhost 5000 %1
pause
