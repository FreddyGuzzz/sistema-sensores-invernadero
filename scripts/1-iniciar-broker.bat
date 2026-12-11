@echo off
chcp 65001 >nul
cd /d "%~dp0.."
title 1 - Broker MOM Seguro (TLS 1.3 :6000 + ACL + HMAC)
java -Dfile.encoding=UTF-8 -cp "broker-eventos\target\classes;broker-eventos\target\lib\*" mx.itson.invernaderos.broker.BrokerEventosMain 6000
pause
