@echo off
chcp 65001 >nul
setlocal enabledelayedexpansion
cd /d "%~dp0.."

if exist .env (
    for /f "usebackq tokens=1,* delims==" %%A in (".env") do (
        if /i "%%A"=="INV_STORE_PASSWORD" set "INV_STORE_PASSWORD=%%B"
    )
)

if "%INV_STORE_PASSWORD%"=="" (
    set /p "INV_STORE_PASSWORD=Ingresa la contraseña local para el keystore PKCS12: "
)

if "%INV_STORE_PASSWORD%"=="" (
    echo Error: debes indicar una contraseña para generar los certificados.
    pause
    exit /b 1
)

if not exist certs mkdir certs
del /f /q certs\keystore.p12 certs\truststore.p12 certs\server-cert.pem certs\gateway-client.p12 certs\gateway-client.pem 2>nul

echo Generando certificados locales X.509 RSA-2048 (PKCS12) para TLS 1.3 y mTLS...
keytool -genkeypair -alias invernadero-server -keyalg RSA -keysize 2048 -sigalg SHA256withRSA -validity 365 -storetype PKCS12 -keystore certs\keystore.p12 -storepass "%INV_STORE_PASSWORD%" -dname "CN=localhost, OU=SistemasDistribuidos, O=ITSON, L=CiudadObregon, ST=Sonora, C=MX" -ext "SAN=dns:localhost,ip:127.0.0.1"
keytool -exportcert -alias invernadero-server -keystore certs\keystore.p12 -storetype PKCS12 -storepass "%INV_STORE_PASSWORD%" -rfc -file certs\server-cert.pem
keytool -importcert -noprompt -alias invernadero-server -file certs\server-cert.pem -keystore certs\truststore.p12 -storetype PKCS12 -storepass "%INV_STORE_PASSWORD%"

keytool -genkeypair -alias gateway-client -keyalg RSA -keysize 2048 -sigalg SHA256withRSA -validity 365 -storetype PKCS12 -keystore certs\gateway-client.p12 -storepass "%INV_STORE_PASSWORD%" -dname "CN=GW-INVERNADERO-01, OU=CampoInvernaderos, O=ITSON, L=CiudadObregon, ST=Sonora, C=MX"
keytool -exportcert -alias gateway-client -keystore certs\gateway-client.p12 -storetype PKCS12 -storepass "%INV_STORE_PASSWORD%" -rfc -file certs\gateway-client.pem
keytool -importcert -noprompt -alias gateway-client -file certs\gateway-client.pem -keystore certs\truststore.p12 -storetype PKCS12 -storepass "%INV_STORE_PASSWORD%"

echo Certificados locales creados en certs\ (ignorados por Git).
pause
