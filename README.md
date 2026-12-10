# Sistema de Sensores en Invernadero

Proyecto final de la materia **Sistemas Distribuidos** (ITSON).

## Integrantes
- Hector Javier Alonso Zaragoza (00000252039)
- Alejandro Rodriguez Lugo (00000251622)
- Daniel Miramontes Uribe (00000252801)
- Jose Alfredo Guzman Moreno (00000252524)
- Alberto Jimenez Garcia (00000252595)

## Modulos del sistema
- `common`: entidades de dominio, eventos pub/sub, cliente TCP seguro del broker y utilidades de seguridad (TLS 1.3, mTLS, HMAC-SHA256, PBKDF2, JWT HS256).
- `broker-eventos`: servidor Publish/Subscribe sobre TLS 1.3 (puerto 6000) con tokens por modulo, ACL por topico, verificacion HMAC y bitacora `datos/broker-events.jsonl`.
- `plataforma-sensores`: ingesta TCP/mTLS binaria para 3 fabricantes (`AgroSense`, `ESP32Custom`, `GreenTechPro`), repositorios SQLite, gestion de sensores, motor de reglas de alarmas, reportes por fecha, API HTTPS (puerto 8443) con JWT RBAC, endpoint BI con `X-API-Key` + Rate Limiting y dashboard web.
- `servicio-notificaciones`: suscriptor de `alarma.activada` con despacho via SMTPS (`AUTH PLAIN`, puerto 2525) y Push HTTPS (Bearer + `X-Signature-SHA256`, puerto 9443).
- `simuladores-externos`: Gateway TCP/mTLS, consumidor BI por HTTPS y receptores SMTPS/Push para pruebas locales.

## Configuracion local (sin secretos en Git)
Los certificados (`certs/`) y el archivo `.env` estan excluidos en `.gitignore`.
1. Copia `.env.example` a `.env` y define tus claves locales.
2. Genera los almacenes PKCS12 locales con:
   ```powershell
   .\scripts\0-generar-certificados.bat
   ```

## Compilar y ejecutar pruebas
Las pruebas usan certificados efimeros en directorios temporales y corren directo tras clonar:
```powershell
mvn clean test package
```

## Ejecutar todos los nodos
```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\iniciar-demo-completa.ps1
```
O con Docker (opcional): `docker compose up --build`
Dashboard web: `https://localhost:8443`