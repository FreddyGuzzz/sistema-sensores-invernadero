package mx.itson.invernaderos.simuladores;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;
import mx.itson.invernaderos.broker.BrokerEventosServer;
import mx.itson.invernaderos.common.events.EventoAlarmaActivada;
import mx.itson.invernaderos.common.events.Topicos;
import mx.itson.invernaderos.common.messaging.BrokerTcpClient;
import mx.itson.invernaderos.common.messaging.JsonUtil;
import mx.itson.invernaderos.common.security.CryptoUtil;
import mx.itson.invernaderos.common.security.SecurityConfig;
import mx.itson.invernaderos.common.security.TlsContextFactory;
import mx.itson.invernaderos.notificaciones.ServicioCorreoSmtp;
import mx.itson.invernaderos.notificaciones.ServicioNotificacionMovilPush;
import mx.itson.invernaderos.plataforma.PlataformaMain;
import mx.itson.invernaderos.plataforma.alarmas.ConfiguracionAlarmasService;
import mx.itson.invernaderos.plataforma.alarmas.MotorReglasSuscriptor;
import mx.itson.invernaderos.plataforma.alarmas.RegistroAlarmasService;
import mx.itson.invernaderos.plataforma.ingesta.DecodificadorFactory;
import mx.itson.invernaderos.plataforma.ingesta.ServidorTcpIngesta;
import mx.itson.invernaderos.plataforma.integracion.ApiRestServer;
import mx.itson.invernaderos.plataforma.persistencia.*;
import mx.itson.invernaderos.plataforma.reportes.ServicioConsultas;
import mx.itson.invernaderos.plataforma.reportes.ServicioReportes;
import mx.itson.invernaderos.plataforma.sensores.RegistroSensoresService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import java.io.*;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Prueba integral de comunicaciones y seguridad (Proyecto Final - Unidad 3).
 * Valida tanto los flujos legítimos cifrados/autenticados como el bloqueo de ataques en cada canal abierto.
 */
class EndToEndSeguridadTest {

    @Test
    void comunicacionesSegurasYBloqueoDeAtaques(@TempDir Path tempDir) throws Exception {
        // Genera certificados X.509 efimeros con clave aleatoria solo para esta ejecucion de pruebas
        String pass = "ephemeral-" + UUID.randomUUID();
        Path keystore = tempDir.resolve("keystore.p12");
        Path gatewayKeystore = tempDir.resolve("gateway-client.p12");
        Path truststore = tempDir.resolve("truststore.p12");
        generarCertificadosEfimeros(tempDir, keystore, gatewayKeystore, truststore, pass);

        try (BrokerEventosServer broker = new BrokerEventosServer(0, tempDir.resolve("broker.jsonl"), keystore, pass)) {
            broker.start();
            int brokerPort = broker.getPort();

            // 1. Mock SMTPS (TLS 1.3 + AUTH PLAIN) y Mock Push HTTPS (TLS 1.3 + Bearer + HMAC)
            CountDownLatch smtpLatch = new CountDownLatch(2);
            CountDownLatch pushLatch = new CountDownLatch(2);
            AtomicInteger correosOk = new AtomicInteger(0);
            AtomicInteger pushOk = new AtomicInteger(0);

            SSLServerSocket mockSmtps = TlsContextFactory.createServerSocket(0, keystore, pass);
            int smtpsPort = mockSmtps.getLocalPort();
            Thread smtpThread = new Thread(() -> {
                while (!mockSmtps.isClosed()) {
                    try (SSLSocket s = (SSLSocket) mockSmtps.accept()) {
                        s.startHandshake();
                        BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                        BufferedWriter out = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8));
                        out.write("220 secure-test-smtp Ready\r\n"); out.flush();
                        String l; boolean auth = false; boolean inData = false;
                        while ((l = in.readLine()) != null) {
                            if (inData) {
                                if (".".equals(l)) {
                                    inData = false; correosOk.incrementAndGet(); smtpLatch.countDown();
                                    out.write("250 Ok\r\n"); out.flush();
                                }
                            } else if (l.startsWith("AUTH PLAIN ")) {
                                String dec = new String(Base64.getDecoder().decode(l.substring(11).trim()), StandardCharsets.UTF_8);
                                String[] p = dec.split("\0");
                                if (p.length >= 3 && SecurityConfig.SMTP_USER.equals(p[1]) && SecurityConfig.SMTP_PASS.equals(p[2])) {
                                    auth = true; out.write("235 Auth OK\r\n");
                                } else {
                                    out.write("535 Auth Failed\r\n");
                                }
                                out.flush();
                            } else if (l.startsWith("MAIL FROM:") || l.startsWith("RCPT TO:")) {
                                out.write(auth ? "250 Ok\r\n" : "530 Auth required\r\n"); out.flush();
                            } else if (l.startsWith("DATA")) {
                                if (!auth) { out.write("530 Auth required\r\n"); out.flush(); }
                                else { inData = true; out.write("354 Go\r\n"); out.flush(); }
                            } else if (l.startsWith("QUIT")) {
                                out.write("221 Bye\r\n"); out.flush(); break;
                            } else {
                                out.write("250 Ok\r\n"); out.flush();
                            }
                        }
                    } catch (IOException ignored) {}
                }
            });
            smtpThread.setDaemon(true);
            smtpThread.start();

            SSLContext srvCtx = TlsContextFactory.createServerContext(keystore, pass);
            HttpsServer mockPush = HttpsServer.create(new InetSocketAddress(0), 0);
            mockPush.setHttpsConfigurator(new HttpsConfigurator(srvCtx) {
                @Override
                public void configure(HttpsParameters params) {
                    SSLParameters p = getSSLContext().getDefaultSSLParameters();
                    p.setProtocols(new String[]{"TLSv1.3", "TLSv1.2"});
                    params.setSSLParameters(p);
                }
            });
            int pushPort = mockPush.getAddress().getPort();
            mockPush.createContext("/push/send", ex -> {
                String auth = ex.getRequestHeaders().getFirst("Authorization");
                String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                String sig = ex.getRequestHeaders().getFirst("X-Signature-SHA256");
                int code; String resp;
                if (!("Bearer " + SecurityConfig.PUSH_BEARER_TOKEN).equals(auth)) {
                    code = 401; resp = "{\"error\":\"no bearer\"}";
                } else if (!CryptoUtil.verifyHmacHex(body, sig, SecurityConfig.PUSH_HMAC_SECRET)) {
                    code = 403; resp = "{\"error\":\"bad hmac\"}";
                } else {
                    pushOk.incrementAndGet(); pushLatch.countDown();
                    code = 200; resp = "{\"status\":\"OK\"}";
                }
                byte[] b = resp.getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(code, b.length);
                try (OutputStream os = ex.getResponseBody()) { os.write(b); }
            });
            mockPush.start();

            // 2. Ensamblar Plataforma Segura (límite BI = 3 req/min para probar HTTP 429)
            DatabaseManager db = new DatabaseManager(tempDir.resolve("secure-test.db"));
            ISensorRepository sensorRepo = new SqliteSensorRepository(db);
            IMedicionRepository medicionRepo = new SqliteMedicionRepository(db);
            IAlarmaRepository alarmaRepo = new SqliteAlarmaRepository(db);

            RegistroSensoresService sensoresService = new RegistroSensoresService(sensorRepo);
            ConfiguracionAlarmasService configAlarmas = new ConfiguracionAlarmasService(alarmaRepo);
            RegistroAlarmasService registroAlarmas = new RegistroAlarmasService(alarmaRepo);
            PlataformaMain.cargarDatosIniciales(sensoresService, configAlarmas);

            try (BrokerTcpClient platBus = new BrokerTcpClient("localhost", brokerPort, truststore, pass, SecurityConfig.TOKEN_INGESTA);
                 BrokerTcpClient notifBus = new BrokerTcpClient("localhost", brokerPort, truststore, pass, SecurityConfig.TOKEN_NOTIFICACIONES);
                 ServidorTcpIngesta tcpServer = new ServidorTcpIngesta(0, new DecodificadorFactory(), platBus, keystore, truststore, pass);
                 ApiRestServer apiRest = new ApiRestServer(
                         0, 3, keystore, pass, sensoresService, configAlarmas, registroAlarmas,
                         new ServicioConsultas(medicionRepo, sensorRepo),
                         new ServicioReportes(new ServicioConsultas(medicionRepo, sensorRepo), sensorRepo))) {

                platBus.registrarTokenModulo("modulo-ingesta-tcp", SecurityConfig.TOKEN_INGESTA);
                platBus.registrarTokenModulo("modulo-persistencia", SecurityConfig.TOKEN_PERSISTENCIA);
                platBus.registrarTokenModulo("modulo-motor-reglas", SecurityConfig.TOKEN_MOTOR_REGLAS);

                new PersistenciaMedicionesSuscriptor(medicionRepo).iniciar(platBus);
                new MotorReglasSuscriptor(alarmaRepo, sensorRepo, platBus).iniciar(platBus);

                ServicioCorreoSmtp canalEmail = new ServicioCorreoSmtp("localhost", smtpsPort, truststore, pass,
                        SecurityConfig.SMTP_USER, SecurityConfig.SMTP_PASS);
                ServicioNotificacionMovilPush canalPush = new ServicioNotificacionMovilPush(
                        "https://localhost:" + pushPort + "/push/send", truststore, pass,
                        SecurityConfig.PUSH_BEARER_TOKEN, SecurityConfig.PUSH_HMAC_SECRET);

                notifBus.suscribir(Topicos.ALARMA_ACTIVADA, "test-notificaciones", env -> {
                    EventoAlarmaActivada ev = JsonUtil.fromJson(env.getPayloadJson(), EventoAlarmaActivada.class);
                    canalEmail.enviar(ev);
                    canalPush.enviar(ev);
                });

                tcpServer.start();
                apiRest.start();
                long limite = System.currentTimeMillis() + 10_000;
                while ((broker.contarSuscriptores(Topicos.MEDICION_RECIBIDA) < 2
                        || broker.contarSuscriptores(Topicos.ALARMA_ACTIVADA) < 1)
                        && System.currentTimeMillis() < limite) {
                    Thread.sleep(50);
                }
                assertEquals(2, broker.contarSuscriptores(Topicos.MEDICION_RECIBIDA));
                assertEquals(1, broker.contarSuscriptores(Topicos.ALARMA_ACTIVADA));

                // === PRUEBA ATAQUE 0a: Conexión TCP en texto plano rechazada por puerto mTLS ===
                try (java.net.Socket plain = new java.net.Socket("localhost", tcpServer.getPort())) {
                    plain.setSoTimeout(2000);
                    plain.getOutputStream().write("TEXTO_PLANO_NO_TLS\n".getBytes(StandardCharsets.UTF_8));
                    plain.getOutputStream().flush();
                    // El servidor TLS responde con alerta TLS fatal (0x15) y cierra la conexión (nunca ACK 0x06)
                    byte[] resp = plain.getInputStream().readAllBytes();
                    assertFalse(resp.length > 0 && resp[0] == ServidorTcpIngesta.ACK,
                            "El servidor mTLS jamás debe aceptar tráfico TCP en texto plano");
                }

                // === PRUEBA ATAQUE 0b: Cliente TLS SIN certificado cliente mTLS rechazado ===
                assertThrows(IOException.class, () -> {
                    try (SSLSocket noCert = TlsContextFactory.createClientSocket("localhost", tcpServer.getPort(), truststore, pass)) {
                        noCert.setSoTimeout(2000);
                        noCert.getOutputStream().write(1);
                        noCert.getOutputStream().flush();
                        if (noCert.getInputStream().read() == -1) throw new IOException("Rechazado por mTLS");
                    }
                });

                // === PRUEBA ATAQUE 1: Gateway con mTLS pero secreto inválido -> AUTH_DENIED (0x18) ===
                try (SSLSocket badGw = TlsContextFactory.createMutualTlsClientSocket("localhost", tcpServer.getPort(), gatewayKeystore, truststore, pass);
                     DataOutputStream out = new DataOutputStream(badGw.getOutputStream());
                     DataInputStream in = new DataInputStream(badGw.getInputStream())) {
                    byte resp = SimuladorGatewayTcpMain.autenticarGateway(out, in, "GW-INTRUSO", "CLAVE-FALSA");
                    assertEquals(ServidorTcpIngesta.AUTH_DENIED, resp);
                }

                // === FLUJO LEGÍTIMO (mTLS + Auth + HMAC) + ATAQUE 2 (HMAC manipulado) ===
                try (SSLSocket gw = TlsContextFactory.createMutualTlsClientSocket("localhost", tcpServer.getPort(), gatewayKeystore, truststore, pass);
                     DataOutputStream out = new DataOutputStream(gw.getOutputStream());
                     DataInputStream in = new DataInputStream(gw.getInputStream())) {

                    assertEquals(ServidorTcpIngesta.ACK, SimuladorGatewayTcpMain.autenticarGateway(
                            out, in, SecurityConfig.GATEWAY_ID, SecurityConfig.GATEWAY_SECRET));

                    // 3 fabricantes firmados correctamente
                    assertEquals(ServidorTcpIngesta.ACK, SimuladorGatewayTcpMain.enviarTramaFirmada(
                            out, in, "AgroSense", SimuladorGatewayTcpMain.crearTramaAgroSense("AGRO-01", 38.5f, 60.0f), false));
                    assertEquals(ServidorTcpIngesta.ACK, SimuladorGatewayTcpMain.enviarTramaFirmada(
                            out, in, "ESP32", SimuladorGatewayTcpMain.crearTramaEsp32(2, 26.25, 85.50), false));
                    assertEquals(ServidorTcpIngesta.ACK, SimuladorGatewayTcpMain.enviarTramaFirmada(
                            out, in, "GreenTech", SimuladorGatewayTcpMain.crearTramaGreenTech("GT01", 77.0, 55.0), false));

                    // Ataque 2: trama con HMAC alterado -> NAK (0x15)
                    assertEquals(ServidorTcpIngesta.NAK, SimuladorGatewayTcpMain.enviarTramaFirmada(
                            out, in, "HMAC-FALSO", SimuladorGatewayTcpMain.crearTramaAgroSense("AGRO-01", 90.0f, 90.0f), true));
                }

                // === PRUEBA ATAQUE 3: Violación de ACL en Broker MOM ===
                assertThrows(SecurityException.class, () ->
                        platBus.publicar(Topicos.ALARMA_ACTIVADA, "modulo-ingesta-tcp", "falsa-alarma"));

                // Verificar notificaciones SMTPS y Push HTTPS
                assertTrue(smtpLatch.await(8, TimeUnit.SECONDS), "Debieron llegar 2 correos SMTPS autenticados");
                assertTrue(pushLatch.await(8, TimeUnit.SECONDS), "Debieron llegar 2 notificaciones Push HTTPS firmadas");
                assertEquals(2, correosOk.get());
                assertEquals(2, pushOk.get());

                Thread.sleep(300);
                assertEquals(3, medicionRepo.listarRecientes(10).size());
                assertEquals(2, alarmaRepo.listarAlarmasRecientes(10).size());

                // === PRUEBAS DE SEGURIDAD EN API HTTPS (JWT + RBAC + API KEY + RATE LIMIT) ===
                HttpClient https = TlsContextFactory.createHttpsClient(truststore, pass);
                String baseUrl = "https://localhost:" + apiRest.getPort();

                // Ataque 4a: GET y POST /api/v1/sensores sin JWT -> 401
                HttpResponse<String> getNoJwt = https.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/sensores"))
                        .GET().build(), HttpResponse.BodyHandlers.ofString());
                assertEquals(401, getNoJwt.statusCode());

                String nuevoSensorJson = "{\"identificador\":\"AGRO-99\",\"invernaderoId\":1,\"marca\":\"AgroSense\",\"modelo\":\"M1\",\"informacionInterpretacion\":\"0x01\"}";
                HttpResponse<String> noJwt = https.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/sensores"))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(nuevoSensorJson)).build(), HttpResponse.BodyHandlers.ofString());
                assertEquals(401, noJwt.statusCode());

                // Ataque 4b: Login como VIEWER ('operador') -> GET devuelve 200 OK, POST devuelve 403 Forbidden
                String viewerJwt = loginJwt(https, baseUrl, "operador", SecurityConfig.OPERADOR_PASS);
                HttpResponse<String> viewerGetOk = https.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/sensores"))
                        .header("Authorization", "Bearer " + viewerJwt)
                        .GET().build(), HttpResponse.BodyHandlers.ofString());
                assertEquals(200, viewerGetOk.statusCode());

                HttpResponse<String> forbidden = https.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/sensores"))
                        .header("Content-Type", "application/json")
                        .header("Authorization", "Bearer " + viewerJwt)
                        .POST(HttpRequest.BodyPublishers.ofString(nuevoSensorJson)).build(), HttpResponse.BodyHandlers.ofString());
                assertEquals(403, forbidden.statusCode());

                // Flujo legítimo: Login como ADMIN -> POST /sensores devuelve 201 Created, PUT estado y PUT cerrar alarma 200 OK
                String adminJwt = loginJwt(https, baseUrl, ApiRestServer.ADMIN_USER, ApiRestServer.ADMIN_PASS_DEMO);
                HttpResponse<String> created = https.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/sensores"))
                        .header("Content-Type", "application/json")
                        .header("Authorization", "Bearer " + adminJwt)
                        .POST(HttpRequest.BodyPublishers.ofString(nuevoSensorJson)).build(), HttpResponse.BodyHandlers.ofString());
                assertEquals(201, created.statusCode());

                HttpResponse<String> desactivado = https.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/sensores/AGRO-99/estado"))
                        .header("Content-Type", "application/json")
                        .header("Authorization", "Bearer " + adminJwt)
                        .PUT(HttpRequest.BodyPublishers.ofString("{\"estado\":\"INACTIVO\"}")).build(), HttpResponse.BodyHandlers.ofString());
                assertEquals(200, desactivado.statusCode());

                HttpResponse<String> alarmaCerrada = https.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/alarmas/historial/1/cerrar"))
                        .header("Authorization", "Bearer " + adminJwt)
                        .PUT(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
                assertEquals(200, alarmaCerrada.statusCode());

                // Ataque 5: BI sin API Key (401), 3 autorizadas (200) y 4ta bloqueada por Rate Limit (429)
                HttpResponse<String> bi401 = https.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/bi/export"))
                        .GET().build(), HttpResponse.BodyHandlers.ofString());
                assertEquals(401, bi401.statusCode());
                assertEquals("nosniff", bi401.headers().firstValue("X-Content-Type-Options").orElse(""));

                for (int i = 0; i < 3; i++) {
                    HttpResponse<String> ok = https.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/bi/export"))
                            .header("X-API-Key", SecurityConfig.BI_API_KEY).GET().build(), HttpResponse.BodyHandlers.ofString());
                    assertEquals(200, ok.statusCode());
                }
                HttpResponse<String> bi429 = https.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/bi/export"))
                        .header("X-API-Key", SecurityConfig.BI_API_KEY).GET().build(), HttpResponse.BodyHandlers.ofString());
                assertEquals(429, bi429.statusCode());

                // === PRUEBA ATAQUE 6: SMTPS sin AUTH PLAIN -> 530 ===
                try (SSLSocket s = TlsContextFactory.createClientSocket("localhost", smtpsPort, truststore, pass);
                     BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                     BufferedWriter out = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8))) {
                    assertTrue(in.readLine().startsWith("220"));
                    out.write("MAIL FROM:<intruder@evil.com>\r\n"); out.flush();
                    assertTrue(in.readLine().startsWith("530"));
                }

                // === PRUEBA ATAQUE 7: Push HTTPS sin Bearer (401) y con HMAC falso (403) ===
                HttpResponse<String> push401 = https.send(HttpRequest.newBuilder(URI.create("https://localhost:" + pushPort + "/push/send"))
                        .POST(HttpRequest.BodyPublishers.ofString("{\"x\":1}")).build(), HttpResponse.BodyHandlers.ofString());
                assertEquals(401, push401.statusCode());

                HttpResponse<String> push403 = https.send(HttpRequest.newBuilder(URI.create("https://localhost:" + pushPort + "/push/send"))
                        .header("Authorization", "Bearer " + SecurityConfig.PUSH_BEARER_TOKEN)
                        .header("X-Signature-SHA256", "0000000000000000")
                        .POST(HttpRequest.BodyPublishers.ofString("{\"x\":1}")).build(), HttpResponse.BodyHandlers.ofString());
                assertEquals(403, push403.statusCode());
            } finally {
                mockSmtps.close();
                mockPush.stop(0);
            }
        }
    }

    private String loginJwt(HttpClient https, String baseUrl, String user, String pass) throws Exception {
        String body = String.format("{\"username\":\"%s\",\"password\":\"%s\"}", user, pass);
        HttpResponse<String> resp = https.send(HttpRequest.newBuilder(URI.create(baseUrl + "/api/v1/auth/login"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, resp.statusCode());
        JsonObject obj = JsonParser.parseString(resp.body()).getAsJsonObject();
        return obj.get("token").getAsString();
    }

    private void generarCertificadosEfimeros(Path dir, Path serverKs, Path gwKs, Path truststore, String pass) throws Exception {
        Path serverPem = dir.resolve("server.pem");
        Path gwPem = dir.resolve("gw.pem");
        runKeytool("keytool", "-genkeypair", "-alias", "server", "-keyalg", "RSA", "-keysize", "2048",
                "-validity", "1", "-storetype", "PKCS12", "-keystore", serverKs.toString(), "-storepass", pass,
                "-dname", "CN=localhost,O=Test", "-ext", "SAN=dns:localhost,ip:127.0.0.1");
        runKeytool("keytool", "-exportcert", "-alias", "server", "-keystore", serverKs.toString(),
                "-storetype", "PKCS12", "-storepass", pass, "-rfc", "-file", serverPem.toString());
        runKeytool("keytool", "-importcert", "-noprompt", "-alias", "server", "-file", serverPem.toString(),
                "-keystore", truststore.toString(), "-storetype", "PKCS12", "-storepass", pass);

        runKeytool("keytool", "-genkeypair", "-alias", "gw", "-keyalg", "RSA", "-keysize", "2048",
                "-validity", "1", "-storetype", "PKCS12", "-keystore", gwKs.toString(), "-storepass", pass,
                "-dname", "CN=GW-INVERNADERO-01,O=Test");
        runKeytool("keytool", "-exportcert", "-alias", "gw", "-keystore", gwKs.toString(),
                "-storetype", "PKCS12", "-storepass", pass, "-rfc", "-file", gwPem.toString());
        runKeytool("keytool", "-importcert", "-noprompt", "-alias", "gw", "-file", gwPem.toString(),
                "-keystore", truststore.toString(), "-storetype", "PKCS12", "-storepass", pass);
    }

    private void runKeytool(String... cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String output = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, p.waitFor(), "Fallo ejecutando keytool: " + output);
    }
}
