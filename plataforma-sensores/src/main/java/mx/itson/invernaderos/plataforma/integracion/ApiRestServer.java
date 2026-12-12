package mx.itson.invernaderos.plataforma.integracion;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;
import mx.itson.invernaderos.common.domain.ReglaAlarma;
import mx.itson.invernaderos.common.domain.Sensor;
import mx.itson.invernaderos.common.messaging.JsonUtil;
import mx.itson.invernaderos.common.security.CryptoUtil;
import mx.itson.invernaderos.common.security.JwtUtil;
import mx.itson.invernaderos.common.security.SecurityConfig;
import mx.itson.invernaderos.common.security.TlsContextFactory;
import mx.itson.invernaderos.plataforma.alarmas.ConfiguracionAlarmasService;
import mx.itson.invernaderos.plataforma.alarmas.RegistroAlarmasService;
import mx.itson.invernaderos.plataforma.reportes.ServicioConsultas;
import mx.itson.invernaderos.plataforma.reportes.ServicioReportes;
import mx.itson.invernaderos.plataforma.sensores.RegistroSensoresService;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

/**
 * Módulo de Integración SEGURO - Servidor HTTPS/REST (TLS 1.3).
 * Seguridad aplicada al canal abierto :8443:
 *  1) Cifrado HTTPS (TLS 1.3) con certificado PKCS12.
 *  2) Autenticación de administradores con contraseñas PBKDF2WithHmacSHA256 y JWT HS256.
 *  3) Autorización RBAC (rol ADMIN requerido en operaciones de escritura).
 *  4) Protección de /api/v1/bi/export mediante X-API-Key en tiempo constante + Rate Limiting (HTTP 429).
 *  5) Cabeceras HTTP de endurecimiento (HSTS, X-Content-Type-Options, X-Frame-Options).
 */
public class ApiRestServer implements AutoCloseable {
    public static final String BI_API_KEY = SecurityConfig.BI_API_KEY;
    public static final String ADMIN_USER = "admin";
    public static final String ADMIN_PASS_DEMO = SecurityConfig.ADMIN_PASS;

    private final int port;
    private final int biMaxRequestsPerMinute;
    private final Path keystorePath;
    private final String storePassword;
    private final RegistroSensoresService sensoresService;
    private final ConfiguracionAlarmasService configAlarmasService;
    private final RegistroAlarmasService registroAlarmasService;
    private final ServicioConsultas servicioConsultas;
    private final ServicioReportes servicioReportes;

    private final Map<String, String> usuariosPbkdf2 = new ConcurrentHashMap<>();
    private final Map<String, String> rolesUsuario = new ConcurrentHashMap<>();
    private final Map<String, Deque<Long>> biRateWindow = new ConcurrentHashMap<>();
    private HttpsServer server;

    public ApiRestServer(int port,
                         RegistroSensoresService sensoresService,
                         ConfiguracionAlarmasService configAlarmasService,
                         RegistroAlarmasService registroAlarmasService,
                         ServicioConsultas servicioConsultas,
                         ServicioReportes servicioReportes) {
        this(port, 30,
                SecurityConfig.resolveCertPath(SecurityConfig.KEYSTORE_PATH),
                SecurityConfig.requireStorePassword(),
                sensoresService, configAlarmasService, registroAlarmasService,
                servicioConsultas, servicioReportes);
    }

    public ApiRestServer(int port,
                         int biMaxRequestsPerMinute,
                         Path keystorePath,
                         String storePassword,
                         RegistroSensoresService sensoresService,
                         ConfiguracionAlarmasService configAlarmasService,
                         RegistroAlarmasService registroAlarmasService,
                         ServicioConsultas servicioConsultas,
                         ServicioReportes servicioReportes) {
        this.port = port;
        this.biMaxRequestsPerMinute = biMaxRequestsPerMinute;
        this.keystorePath = keystorePath;
        this.storePassword = storePassword;
        this.sensoresService = sensoresService;
        this.configAlarmasService = configAlarmasService;
        this.registroAlarmasService = registroAlarmasService;
        this.servicioConsultas = servicioConsultas;
        this.servicioReportes = servicioReportes;

        // Credenciales almacenadas como hash salteado PBKDF2WithHmacSHA256 (nunca texto plano)
        usuariosPbkdf2.put(ADMIN_USER, CryptoUtil.hashPassword(ADMIN_PASS_DEMO));
        rolesUsuario.put(ADMIN_USER, "ADMIN");
        usuariosPbkdf2.put("operador", CryptoUtil.hashPassword(SecurityConfig.OPERADOR_PASS));
        rolesUsuario.put("operador", "VIEWER");
    }

    public void start() throws Exception {
        SSLContext sslContext = TlsContextFactory.createServerContext(keystorePath, storePassword);
        server = HttpsServer.create(new InetSocketAddress(port), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(sslContext) {
            @Override
            public void configure(HttpsParameters params) {
                SSLParameters sslParams = getSSLContext().getDefaultSSLParameters();
                sslParams.setProtocols(new String[]{"TLSv1.3", "TLSv1.2"});
                params.setSSLParameters(sslParams);
            }
        });
        server.setExecutor(Executors.newFixedThreadPool(8));

        server.createContext("/", this::handleDashboard);
        server.createContext("/api/v1/health", this::handleHealth);
        server.createContext("/api/v1/auth/login", this::handleLogin);
        server.createContext("/api/v1/invernaderos", this::handleInvernaderos);
        server.createContext("/api/v1/sensores", this::handleSensores);
        server.createContext("/api/v1/alarmas/reglas", this::handleReglasAlarma);
        server.createContext("/api/v1/alarmas/historial", this::handleHistorialAlarmas);
        server.createContext("/api/v1/reportes/series", this::handleReporteSeries);
        server.createContext("/api/v1/reportes/promedios", this::handleReportePromedios);
        server.createContext("/api/v1/bi/export", this::handleBiExport);

        server.start();
        System.out.printf("[API-HTTPS] Servidor HTTPS/REST (TLS 1.3) escuchando en https://localhost:%d%n",
                server.getAddress().getPort());
        System.out.println("[API-HTTPS] Login JWT habilitado en POST /api/v1/auth/login (PBKDF2 + HS256)");
        System.out.printf("[API-HTTPS] Endpoint BI: X-API-Key + Rate Limit (%d req/min)%n", biMaxRequestsPerMinute);
    }

    private void handleLogin(HttpExchange ex) throws IOException {
        if (manejarOptions(ex)) return;
        if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
            enviarJson(ex, 405, Map.of("error", "Use POST para autenticarse"));
            return;
        }
        try {
            JsonObject body = JsonParser.parseString(leerCuerpo(ex)).getAsJsonObject();
            String user = body.has("username") ? body.get("username").getAsString() : "";
            String pass = body.has("password") ? body.get("password").getAsString() : "";

            String storedHash = usuariosPbkdf2.get(user);
            if (storedHash == null || !CryptoUtil.verifyPassword(pass, storedHash)) {
                System.err.printf("[API-HTTPS][AUTH-FAIL] Intento fallido de login para usuario '%s' desde %s%n",
                        user, ex.getRemoteAddress());
                enviarJson(ex, 401, Map.of("error", "Credenciales inválidas"));
                return;
            }
            String role = rolesUsuario.get(user);
            String jwt = JwtUtil.generarToken(user, role, 3600, SecurityConfig.JWT_SECRET);
            System.out.printf("[API-HTTPS][JWT-OK] Token HS256 emitido para '%s' (rol=%s)%n", user, role);
            enviarJson(ex, 200, Map.of(
                    "token", jwt,
                    "tokenType", "Bearer",
                    "username", user,
                    "role", role,
                    "expiresInSeconds", 3600
            ));
        } catch (Exception e) {
            enviarJson(ex, 400, Map.of("error", "Payload JSON inválido"));
        }
    }

    private JwtUtil.JwtClaims exigirAutenticado(HttpExchange ex) throws IOException {
        String authHeader = ex.getRequestHeaders().getFirst("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            System.err.printf("[API-HTTPS][JWT-DENIED] Petición sin Bearer JWT en %s %s%n",
                    ex.getRequestMethod(), ex.getRequestURI().getPath());
            enviarJson(ex, 401, Map.of("error", "Se requiere autenticación JWT (Authorization: Bearer <token>)"));
            return null;
        }
        String token = authHeader.substring("Bearer ".length()).trim();
        try {
            return JwtUtil.validarToken(token, SecurityConfig.JWT_SECRET);
        } catch (SecurityException se) {
            System.err.printf("[API-HTTPS][JWT-INVALID] %s%n", se.getMessage());
            enviarJson(ex, 401, Map.of("error", se.getMessage()));
            return null;
        }
    }

    private JwtUtil.JwtClaims exigirRolAdmin(HttpExchange ex) throws IOException {
        JwtUtil.JwtClaims claims = exigirAutenticado(ex);
        if (claims == null) return null;
        if (!"ADMIN".equalsIgnoreCase(claims.role())) {
            System.err.printf("[API-HTTPS][RBAC-DENIED] Usuario '%s' con rol '%s' intentó operación ADMIN%n",
                    claims.subject(), claims.role());
            enviarJson(ex, 403, Map.of("error", "Acceso prohibido: se requiere rol ADMIN"));
            return null;
        }
        return claims;
    }

    private void handleDashboard(HttpExchange ex) throws IOException {
        if (!"/".equals(ex.getRequestURI().getPath())) {
            enviarJson(ex, 404, Map.of("error", "Recurso no encontrado"));
            return;
        }
        try (InputStream is = getClass().getResourceAsStream("/web/index.html")) {
            if (is == null) {
                enviarTexto(ex, 200, "text/plain; charset=UTF-8", "Plataforma Segura de Sensores - HTTPS Activo");
                return;
            }
            byte[] html = is.readAllBytes();
            aplicarCabecerasSeguridad(ex);
            ex.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
            ex.sendResponseHeaders(200, html.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(html);
            }
        }
    }

    private void handleHealth(HttpExchange ex) throws IOException {
        enviarJson(ex, 200, Map.of(
                "servicio", "Plataforma Segura de Sensores en Invernadero",
                "transporte", "HTTPS TLS 1.3",
                "estado", "OK",
                "timestamp", Instant.now().toString()
        ));
    }

    private void handleInvernaderos(HttpExchange ex) throws IOException {
        if (manejarOptions(ex)) return;
        if (exigirAutenticado(ex) == null) return;
        String path = ex.getRequestURI().getPath();
        if ("GET".equalsIgnoreCase(ex.getRequestMethod())) {
            if (path.matches("/api/v1/invernaderos/\\d+/promedio")) {
                String[] parts = path.split("/");
                Long invId = Long.parseLong(parts[4]);
                Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
                enviarJson(ex, 200, servicioConsultas.calcularPromedioInvernadero(invId, q.get("desde"), q.get("hasta")));
                return;
            }
            enviarJson(ex, 200, sensoresService.listarInvernaderos());
            return;
        }
        enviarJson(ex, 405, Map.of("error", "Método no permitido"));
    }

    private void handleSensores(HttpExchange ex) throws IOException {
        if (manejarOptions(ex)) return;
        String method = ex.getRequestMethod().toUpperCase();
        String path = ex.getRequestURI().getPath();
        if ("GET".equals(method)) {
            if (exigirAutenticado(ex) == null) return;
            enviarJson(ex, 200, sensoresService.listarSensores());
        } else if ("POST".equals(method)) {
            JwtUtil.JwtClaims claims = exigirRolAdmin(ex);
            if (claims == null) return;
            Sensor sensor = JsonUtil.fromJson(leerCuerpo(ex), Sensor.class);
            try {
                Sensor creado = sensoresService.registrarSensor(sensor);
                System.out.printf("[API-HTTPS][ADMIN=%s] Nuevo sensor registrado: %s (%s)%n",
                        claims.subject(), creado.getIdentificador(), creado.getMarca());
                enviarJson(ex, 201, creado);
            } catch (IllegalArgumentException e) {
                enviarJson(ex, 400, Map.of("error", e.getMessage()));
            }
        } else if ("PUT".equals(method) && path.matches("/api/v1/sensores/[^/]+/estado")) {
            JwtUtil.JwtClaims claims = exigirRolAdmin(ex);
            if (claims == null) return;
            String[] parts = path.split("/");
            String sensorId = URLDecoder.decode(parts[4], StandardCharsets.UTF_8);
            Map<?, ?> body = JsonUtil.fromJson(leerCuerpo(ex), Map.class);
            String estado = body != null && body.get("estado") != null ? body.get("estado").toString() : "ACTIVO";
            boolean ok = sensoresService.cambiarEstado(sensorId, estado);
            enviarJson(ex, ok ? 200 : 404, Map.of("sensorId", sensorId, "estado", estado, "actualizado", ok));
        } else {
            enviarJson(ex, 405, Map.of("error", "Método no permitido"));
        }
    }

    private void handleReglasAlarma(HttpExchange ex) throws IOException {
        if (manejarOptions(ex)) return;
        String method = ex.getRequestMethod().toUpperCase();
        String path = ex.getRequestURI().getPath();
        if ("GET".equals(method)) {
            if (exigirAutenticado(ex) == null) return;
            enviarJson(ex, 200, configAlarmasService.listarReglas());
        } else if ("POST".equals(method)) {
            JwtUtil.JwtClaims claims = exigirRolAdmin(ex);
            if (claims == null) return;
            ReglaAlarma regla = JsonUtil.fromJson(leerCuerpo(ex), ReglaAlarma.class);
            try {
                ReglaAlarma creada = configAlarmasService.crearRegla(regla);
                System.out.printf("[API-HTTPS][ADMIN=%s] Nueva regla #%d: sensor=%s %s %.2f%n",
                        claims.subject(), creada.getId(), creada.getSensorId(), creada.getTipo(), creada.getValorUmbral());
                enviarJson(ex, 201, creada);
            } catch (IllegalArgumentException e) {
                enviarJson(ex, 400, Map.of("error", e.getMessage()));
            }
        } else if ("DELETE".equals(method) && path.matches("/api/v1/alarmas/reglas/\\d+")) {
            if (exigirRolAdmin(ex) == null) return;
            Long id = Long.parseLong(path.substring(path.lastIndexOf('/') + 1));
            boolean ok = configAlarmasService.eliminarRegla(id);
            enviarJson(ex, ok ? 200 : 404, Map.of("reglaId", id, "eliminada", ok));
        } else {
            enviarJson(ex, 405, Map.of("error", "Método no permitido"));
        }
    }

    private void handleHistorialAlarmas(HttpExchange ex) throws IOException {
        if (manejarOptions(ex)) return;
        String method = ex.getRequestMethod().toUpperCase();
        String path = ex.getRequestURI().getPath();
        if ("PUT".equals(method) && path.matches("/api/v1/alarmas/historial/\\d+/cerrar")) {
            if (exigirRolAdmin(ex) == null) return;
            String[] parts = path.split("/");
            Long id = Long.parseLong(parts[5]);
            boolean ok = registroAlarmasService.cerrarAlarma(id);
            enviarJson(ex, ok ? 200 : 404, Map.of("alarmaId", id, "cerrada", ok));
            return;
        }
        if (exigirAutenticado(ex) == null) return;
        Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
        int limite = Integer.parseInt(q.getOrDefault("limite", "50"));
        enviarJson(ex, 200, registroAlarmasService.listarRecientes(limite));
    }

    private void handleReporteSeries(HttpExchange ex) throws IOException {
        if (manejarOptions(ex)) return;
        if (exigirAutenticado(ex) == null) return;
        Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
        enviarJson(ex, 200, servicioReportes.generarReporteSeries(q.get("sensorId"), q.get("desde"), q.get("hasta")));
    }

    private void handleReportePromedios(HttpExchange ex) throws IOException {
        if (manejarOptions(ex)) return;
        if (exigirAutenticado(ex) == null) return;
        Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
        enviarJson(ex, 200, servicioReportes.generarResumenInvernaderos(q.get("desde"), q.get("hasta")));
    }

    private void handleBiExport(HttpExchange ex) throws IOException {
        if (manejarOptions(ex)) return;
        String apiKey = ex.getRequestHeaders().getFirst("X-API-Key");
        if (!CryptoUtil.constantTimeEquals(BI_API_KEY, apiKey)) {
            System.err.printf("[API-HTTPS][BI-401] Acceso denegado desde %s - X-API-Key inválida o ausente%n",
                    ex.getRemoteAddress());
            enviarJson(ex, 401, Map.of("error", "No autorizado. Se requiere encabezado X-API-Key válido."));
            return;
        }

        // Control de tasa (Rate Limiting por ventana deslizante de 60s)
        String clientKey = ex.getRemoteAddress().getAddress().getHostAddress();
        if (!permitirPeticionBi(clientKey)) {
            System.err.printf("[API-HTTPS][BI-429] Límite de frecuencia excedido (%d req/min) para %s%n",
                    biMaxRequestsPerMinute, clientKey);
            enviarJson(ex, 429, Map.of("error", "Demasiadas peticiones. Límite de tasa excedido para BI."));
            return;
        }

        Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
        var mediciones = servicioConsultas.consultarTodas(q.get("desde"), q.get("hasta"));
        var promedios = servicioReportes.generarResumenInvernaderos(q.get("desde"), q.get("hasta"));

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("generadoEn", Instant.now().toString());
        payload.put("fuente", "Plataforma Segura de Sensores - API Integración BI (HTTPS TLS 1.3)");
        payload.put("totalRegistros", mediciones.size());
        payload.put("promediosPorInvernadero", promedios);
        payload.put("mediciones", mediciones);

        System.out.printf("[API-HTTPS][BI-200] Exportación segura -> %d mediciones entregadas a %s%n",
                mediciones.size(), ex.getRemoteAddress());
        enviarJson(ex, 200, payload);
    }

    private boolean permitirPeticionBi(String clientKey) {
        long now = System.currentTimeMillis();
        long cutoff = now - 60_000L;
        Deque<Long> timestamps = biRateWindow.computeIfAbsent(clientKey, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst() < cutoff) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= biMaxRequestsPerMinute) {
                return false;
            }
            timestamps.addLast(now);
            return true;
        }
    }

    private void aplicarCabecerasSeguridad(HttpExchange ex) {
        ex.getResponseHeaders().set("Strict-Transport-Security", "max-age=31536000; includeSubDomains");
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        ex.getResponseHeaders().set("X-Frame-Options", "DENY");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
    }

    private boolean manejarOptions(HttpExchange ex) throws IOException {
        aplicarCabecerasSeguridad(ex);
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        ex.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
        ex.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type, X-API-Key, Authorization");
        if ("OPTIONS".equalsIgnoreCase(ex.getRequestMethod())) {
            ex.sendResponseHeaders(204, -1);
            return true;
        }
        return false;
    }

    private void enviarJson(HttpExchange ex, int status, Object body) throws IOException {
        enviarTexto(ex, status, "application/json; charset=UTF-8", JsonUtil.toJson(body));
    }

    private void enviarTexto(HttpExchange ex, int status, String contentType, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        aplicarCabecerasSeguridad(ex);
        ex.getResponseHeaders().set("Content-Type", contentType);
        ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
    }

    private String leerCuerpo(HttpExchange ex) throws IOException {
        try (InputStream is = ex.getRequestBody()) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> map = new HashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) return map;
        for (String pair : rawQuery.split("&")) {
            int idx = pair.indexOf('=');
            if (idx > 0) {
                String k = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8);
                String v = URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8);
                map.put(k, v);
            }
        }
        return map;
    }

    public int getPort() {
        return server != null ? server.getAddress().getPort() : port;
    }

    @Override
    public void close() {
        if (server != null) server.stop(0);
    }
}
