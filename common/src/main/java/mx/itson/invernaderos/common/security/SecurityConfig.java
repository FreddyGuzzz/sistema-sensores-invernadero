package mx.itson.invernaderos.common.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Carga la configuracion de seguridad desde variables de entorno o archivo local .env
 * (ignorado por Git). No almacena credenciales reales en el codigo fuente.
 */
public final class SecurityConfig {
    private static final Map<String, String> DOT_ENV = cargarArchivoEnv();

    public static final String KEYSTORE_PATH = setting("INV_KEYSTORE_PATH", "certs/keystore.p12");
    public static final String TRUSTSTORE_PATH = setting("INV_TRUSTSTORE_PATH", "certs/truststore.p12");
    public static final String GATEWAY_KEYSTORE_PATH = setting("INV_GATEWAY_KEYSTORE_PATH", "certs/gateway-client.p12");
    public static final String STORE_PASSWORD = setting("INV_STORE_PASSWORD", "");

    public static final String GATEWAY_ID = setting("INV_GATEWAY_ID", "GW-INVERNADERO-01");
    public static final String GATEWAY_SECRET = setting("INV_GATEWAY_SECRET", "dev-gateway-hmac");

    public static final String MOM_HMAC_SECRET = setting("INV_MOM_HMAC_SECRET", "dev-mom-hmac");
    public static final String TOKEN_INGESTA = setting("INV_TOKEN_INGESTA", "dev-tok-ingesta");
    public static final String TOKEN_PERSISTENCIA = setting("INV_TOKEN_PERSISTENCIA", "dev-tok-persistencia");
    public static final String TOKEN_MOTOR_REGLAS = setting("INV_TOKEN_MOTOR", "dev-tok-motor");
    public static final String TOKEN_NOTIFICACIONES = setting("INV_TOKEN_NOTIF", "dev-tok-notif");

    public static final String JWT_SECRET = setting("INV_JWT_SECRET", "dev-jwt-signing-key-solo-pruebas-locales");
    public static final String BI_API_KEY = setting("INV_BI_API_KEY", "dev-bi-api-key");

    public static final String SMTP_USER = setting("INV_SMTP_USER", "alertas@invernaderos.mx");
    public static final String SMTP_PASS = setting("INV_SMTP_PASS", "dev-smtp-local");

    public static final String PUSH_BEARER_TOKEN = setting("INV_PUSH_BEARER", "dev-push-bearer");
    public static final String PUSH_HMAC_SECRET = setting("INV_PUSH_HMAC", "dev-push-hmac");

    public static final String ADMIN_PASS = setting("INV_ADMIN_PASS", "dev-admin-local");
    public static final String OPERADOR_PASS = setting("INV_OPERADOR_PASS", "dev-operador-local");

    private SecurityConfig() {
    }

    public static String requireStorePassword() {
        if (STORE_PASSWORD == null || STORE_PASSWORD.isBlank()) {
            throw new IllegalStateException(
                    "Falta INV_STORE_PASSWORD. Copia .env.example a .env y ejecuta scripts\\0-generar-certificados.bat");
        }
        return STORE_PASSWORD;
    }

    public static Path resolveCertPath(String configured) {
        Path p = Path.of(configured);
        if (p.toFile().exists()) return p;
        Path parent = Path.of("..").resolve(configured).normalize();
        if (parent.toFile().exists()) return parent;
        return p;
    }

    private static String setting(String key, String fallback) {
        String envVal = System.getenv(key);
        if (envVal != null && !envVal.isBlank()) return envVal.trim();
        String fileVal = DOT_ENV.get(key);
        if (fileVal != null && !fileVal.isBlank()) return fileVal.trim();
        return fallback;
    }

    private static Map<String, String> cargarArchivoEnv() {
        Map<String, String> map = new HashMap<>();
        Path[] candidatos = new Path[]{Path.of(".env"), Path.of("..").resolve(".env")};
        for (Path p : candidatos) {
            if (Files.isRegularFile(p)) {
                try {
                    for (String raw : Files.readAllLines(p, StandardCharsets.UTF_8)) {
                        String line = raw.trim();
                        if (line.isEmpty() || line.startsWith("#")) continue;
                        int eq = line.indexOf('=');
                        if (eq > 0) {
                            map.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
                        }
                    }
                    break;
                } catch (IOException ignored) {
                }
            }
        }
        return map;
    }
}
