package mx.itson.invernaderos.simuladores;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsParameters;
import com.sun.net.httpserver.HttpsServer;
import mx.itson.invernaderos.common.security.CryptoUtil;
import mx.itson.invernaderos.common.security.SecurityConfig;
import mx.itson.invernaderos.common.security.TlsContextFactory;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import java.io.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Base64;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Simulador SEGURO de Proveedores Externos de Notificación:
 *  1) Servidor SMTPS (TLS 1.3 puerto 2525) exigiendo AUTH PLAIN.
 *  2) Pasarela Push Móvil HTTPS (TLS 1.3 puerto 9443) exigiendo Bearer Token + X-Signature-SHA256.
 */
public class SimuladorProveedoresMain {
    public static void main(String[] args) throws Exception {
        int smtpsPort = args.length > 0 ? Integer.parseInt(args[0]) : 2525;
        int pushHttpsPort = args.length > 1 ? Integer.parseInt(args[1]) : 9443;

        Path keystore = SecurityConfig.resolveCertPath(SecurityConfig.KEYSTORE_PATH);
        String storePass = SecurityConfig.requireStorePassword();
        ExecutorService pool = Executors.newCachedThreadPool();

        // 1. Servidor SMTPS (TLS 1.3 + AUTH PLAIN)
        SSLServerSocket smtpsServer = TlsContextFactory.createServerSocket(smtpsPort, keystore, storePass);
        pool.submit(() -> {
            while (!smtpsServer.isClosed()) {
                try {
                    SSLSocket client = (SSLSocket) smtpsServer.accept();
                    pool.submit(() -> manejarSesionSmtps(client));
                } catch (IOException ignored) {}
            }
        });

        // 2. Pasarela Push HTTPS (TLS 1.3 + Bearer + HMAC-SHA256)
        SSLContext sslContext = TlsContextFactory.createServerContext(keystore, storePass);
        HttpsServer pushServer = HttpsServer.create(new InetSocketAddress(pushHttpsPort), 0);
        pushServer.setHttpsConfigurator(new HttpsConfigurator(sslContext) {
            @Override
            public void configure(HttpsParameters params) {
                SSLParameters p = getSSLContext().getDefaultSSLParameters();
                p.setProtocols(new String[]{"TLSv1.3", "TLSv1.2"});
                params.setSSLParameters(p);
            }
        });
        pushServer.setExecutor(Executors.newFixedThreadPool(4));
        pushServer.createContext("/push/send", ex -> {
            String auth = ex.getRequestHeaders().getFirst("Authorization");
            String expectedAuth = "Bearer " + SecurityConfig.PUSH_BEARER_TOKEN;
            if (!CryptoUtil.constantTimeEquals(expectedAuth, auth)) {
                System.err.println("[PUSH-HTTPS][401] Token Bearer ausente o inválido.");
                responder(ex, 401, "{\"error\":\"Bearer token inválido\"}");
                return;
            }
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String sig = ex.getRequestHeaders().getFirst("X-Signature-SHA256");
            if (!CryptoUtil.verifyHmacHex(body, sig, SecurityConfig.PUSH_HMAC_SECRET)) {
                System.err.println("[PUSH-HTTPS][403] Firma HMAC-SHA256 inválida.");
                responder(ex, 403, "{\"error\":\"Firma X-Signature-SHA256 inválida\"}");
                return;
            }

            System.out.println("\n================ [PUSH MOVIL HTTPS VERIFICADO] ================");
            System.out.println(" Timestamp  : " + Instant.now());
            System.out.println(" Seguridad  : HTTPS TLS 1.3 + Bearer OK + HMAC-SHA256 OK");
            System.out.println(" Payload    : " + body);
            System.out.println("===============================================================\n");
            responder(ex, 200, "{\"status\":\"DELIVERED\",\"provider\":\"PasarelaPushLocal\"}");
        });
        pushServer.start();

        System.out.println("====================================================================");
        System.out.println(" [PROVEEDORES EXTERNOS SEGUROS] Activos");
        System.out.printf("  - Servidor SMTPS (Correo)  : TLS 1.3 puerto %d (AUTH PLAIN)%n", smtpsPort);
        System.out.printf("  - Pasarela Push (Móvil)    : https://localhost:%d/push/send (Bearer + HMAC)%n", pushHttpsPort);
        System.out.println("====================================================================");

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try { smtpsServer.close(); } catch (IOException ignored) {}
            pushServer.stop(0);
            pool.shutdownNow();
        }));
        Thread.currentThread().join();
    }

    private static void manejarSesionSmtps(SSLSocket socket) {
        try (socket) {
            socket.startHandshake();
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            BufferedWriter out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));

            escribir(out, "220 secure-smtp.invernaderos.mx ESMTP TLS Ready");
            String line;
            boolean autenticado = false;
            String from = "", to = "";
            StringBuilder data = new StringBuilder();
            boolean leyendoData = false;

            while ((line = in.readLine()) != null) {
                if (leyendoData) {
                    if (".".equals(line)) {
                        leyendoData = false;
                        System.out.println("\n================ [CORREO SMTPS VERIFICADO] ====================");
                        System.out.println(" Timestamp  : " + Instant.now());
                        System.out.println(" Seguridad  : " + socket.getSession().getProtocol() + " + AUTH PLAIN OK");
                        System.out.println(" MAIL FROM  : " + from);
                        System.out.println(" RCPT TO    : " + to);
                        System.out.println(" --- Contenido ---");
                        System.out.print(data);
                        System.out.println("===============================================================\n");
                        escribir(out, "250 2.0.0 Ok: queued");
                    } else {
                        data.append(line).append(System.lineSeparator());
                    }
                    continue;
                }

                String upper = line.toUpperCase();
                if (upper.startsWith("EHLO") || upper.startsWith("HELO")) {
                    escribir(out, "250 secure-smtp.invernaderos.mx AUTH PLAIN");
                } else if (upper.startsWith("AUTH PLAIN ")) {
                    String b64 = line.substring("AUTH PLAIN ".length()).trim();
                    String decoded = new String(Base64.getDecoder().decode(b64), StandardCharsets.UTF_8);
                    String[] parts = decoded.split("\0");
                    boolean ok = parts.length >= 3
                            && CryptoUtil.constantTimeEquals(SecurityConfig.SMTP_USER, parts[1])
                            && CryptoUtil.constantTimeEquals(SecurityConfig.SMTP_PASS, parts[2]);
                    if (ok) {
                        autenticado = true;
                        escribir(out, "235 2.7.0 Authentication successful");
                    } else {
                        System.err.println("[SMTPS-EXT][535] Credenciales AUTH PLAIN inválidas.");
                        escribir(out, "535 5.7.8 Authentication credentials invalid");
                    }
                } else if (upper.startsWith("MAIL FROM:")) {
                    if (!autenticado) {
                        System.err.println("[SMTPS-EXT][530] Intento de MAIL FROM sin autenticación.");
                        escribir(out, "530 5.7.0 Authentication required");
                    } else {
                        from = line.substring(10).trim();
                        escribir(out, "250 2.1.0 Ok");
                    }
                } else if (upper.startsWith("RCPT TO:")) {
                    if (!autenticado) {
                        escribir(out, "530 5.7.0 Authentication required");
                    } else {
                        to = line.substring(8).trim();
                        escribir(out, "250 2.1.5 Ok");
                    }
                } else if (upper.equals("DATA")) {
                    if (!autenticado) {
                        escribir(out, "530 5.7.0 Authentication required");
                    } else {
                        leyendoData = true;
                        data.setLength(0);
                        escribir(out, "354 End data with <CR><LF>.<CR><LF>");
                    }
                } else if (upper.equals("QUIT")) {
                    escribir(out, "221 2.0.0 Bye");
                    break;
                } else {
                    escribir(out, "250 Ok");
                }
            }
        } catch (IOException e) {
            System.err.println("[SMTPS-EXT][SEGURIDAD] Sesión TLS rechazada o cerrada: " + e.getMessage());
        }
    }

    private static void responder(com.sun.net.httpserver.HttpExchange ex, int status, String json) throws IOException {
        byte[] b = json.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json");
        ex.sendResponseHeaders(status, b.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(b);
        }
    }

    private static void escribir(BufferedWriter out, String msg) throws IOException {
        out.write(msg + "\r\n");
        out.flush();
    }
}
