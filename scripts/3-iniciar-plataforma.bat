@echo off
chcp 65001 >nul
cd /d "%~dp0.."
title 3 - Plataforma Segura (TCP/TLS :5000 y HTTPS :8443)
java -Dfile.encoding=UTF-8 -cp "plataforma-sensores\target\classes;plataforma-sensores\target\lib\*" mx.itson.invernaderos.plataforma.PlataformaMain 5000 8443 localhost 6000
pause
