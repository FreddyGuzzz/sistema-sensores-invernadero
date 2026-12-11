@echo off
chcp 65001 >nul
cd /d "%~dp0.."
title 4 - Servicio de Notificaciones Seguro (TLS MOM -> SMTPS / HTTPS Push)
java -Dfile.encoding=UTF-8 -cp "servicio-notificaciones\target\classes;servicio-notificaciones\target\lib\*" mx.itson.invernaderos.notificaciones.NotificacionesMain localhost 6000 localhost 2525 https://localhost:9443/push/send
pause
