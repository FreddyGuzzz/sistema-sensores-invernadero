# Lanza los 6 procesos distribuidos en ventanas separadas
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

if (-not (Test-Path "$root\.env")) {
    Write-Host "Falta el archivo .env. Copia .env.example a .env y define tus claves locales." -ForegroundColor Yellow
    exit 1
}
if (-not (Test-Path "$root\certs\keystore.p12")) {
    Write-Host "Faltan los certificados locales. Ejecuta primero scripts\0-generar-certificados.bat" -ForegroundColor Yellow
    exit 1
}

Write-Host "Compilando proyecto Maven..." -ForegroundColor Cyan
mvn -q package -DskipTests
if ($LASTEXITCODE -ne 0) {
    Write-Error "Fallo la compilacion Maven."
    exit 1
}

Write-Host "Iniciando nodos en orden..." -ForegroundColor Green
Start-Process cmd.exe -ArgumentList "/k", "`"$root\scripts\1-iniciar-broker.bat`""
Start-Sleep -Seconds 2
Start-Process cmd.exe -ArgumentList "/k", "`"$root\scripts\2-iniciar-proveedores-externos.bat`""
Start-Sleep -Seconds 2
Start-Process cmd.exe -ArgumentList "/k", "`"$root\scripts\3-iniciar-plataforma.bat`""
Start-Sleep -Seconds 3
Start-Process cmd.exe -ArgumentList "/k", "`"$root\scripts\4-iniciar-notificaciones.bat`""
Start-Sleep -Seconds 2
Start-Process cmd.exe -ArgumentList "/k", "`"$root\scripts\5-iniciar-gateway-tcp.bat`""
Start-Sleep -Seconds 2
Start-Process cmd.exe -ArgumentList "/k", "`"$root\scripts\6-iniciar-sistema-bi.bat`""

Write-Host "Listo. Abre https://localhost:8443 en tu navegador." -ForegroundColor Yellow
