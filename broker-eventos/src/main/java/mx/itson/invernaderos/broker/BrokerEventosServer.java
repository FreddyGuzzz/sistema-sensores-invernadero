package mx.itson.invernaderos.broker;

import mx.itson.invernaderos.common.events.EventoEnvelope;
import mx.itson.invernaderos.common.events.Topicos;
import mx.itson.invernaderos.common.messaging.JsonUtil;
import mx.itson.invernaderos.common.security.CryptoUtil;
import mx.itson.invernaderos.common.security.SecurityConfig;
import mx.itson.invernaderos.common.security.TlsContextFactory;

import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Servidor Broker de Eventos SEGURO (MOM Publish/Subscribe sobre TLS 1.3).
 * Aplica:
 *  1) Confidencialidad en tránsito mediante TLS 1.3 (SSLServerSocket PKCS12).
 *  2) Autenticación por token y Control de Acceso por Tópico (ACL - mínimo privilegio).
 *  3) Integridad de eventos verificada con firma HMAC-SHA256.
 */
public class BrokerEventosServer implements AutoCloseable {
    private final int port;
    private final Path journalPath;
    private final Path keystorePath;
    private final String storePassword;

    private final Map<String, Set<String>> aclPublish = Map.of(
            SecurityConfig.TOKEN_INGESTA, Set.of(Topicos.MEDICION_RECIBIDA),
            SecurityConfig.TOKEN_MOTOR_REGLAS, Set.of(Topicos.ALARMA_ACTIVADA)
    );
    private final Map<String, Set<String>> aclSubscribe = Map.of(
            SecurityConfig.TOKEN_PERSISTENCIA, Set.of(Topicos.MEDICION_RECIBIDA),
            SecurityConfig.TOKEN_MOTOR_REGLAS, Set.of(Topicos.MEDICION_RECIBIDA),
            SecurityConfig.TOKEN_NOTIFICACIONES, Set.of(Topicos.ALARMA_ACTIVADA)
    );

    private final Map<String, CopyOnWriteArrayList<SuscriptorConexion>> suscripciones = new ConcurrentHashMap<>();
    private final ExecutorService clientPool = Executors.newCachedThreadPool();
    private final ExecutorService dispatchPool = Executors.newFixedThreadPool(4);
    private final AtomicLong totalEventosPublicados = new AtomicLong(0);
    private SSLServerSocket serverSocket;
    private volatile boolean running = false;

    private static class SuscriptorConexion {
        final String clienteId;
        final SSLSocket socket;
        final BufferedWriter writer;

        SuscriptorConexion(String clienteId, SSLSocket socket, BufferedWriter writer) {
            this.clienteId = clienteId;
            this.socket = socket;
            this.writer = writer;
        }

        synchronized boolean enviar(String jsonLine) {
            try {
                writer.write(jsonLine);
                writer.newLine();
                writer.flush();
                return true;
            } catch (IOException e) {
                return false;
            }
        }
    }

    public BrokerEventosServer(int port, Path journalPath) {
        this(port, journalPath, SecurityConfig.resolveCertPath(SecurityConfig.KEYSTORE_PATH), SecurityConfig.requireStorePassword());
    }

    public BrokerEventosServer(int port, Path journalPath, Path keystorePath, String storePassword) {
        this.port = port;
        this.journalPath = journalPath;
        this.keystorePath = keystorePath;
        this.storePassword = storePassword;
    }

    public void start() throws Exception {
        if (journalPath != null && journalPath.getParent() != null) {
            Files.createDirectories(journalPath.getParent());
        }
        serverSocket = TlsContextFactory.createServerSocket(port, keystorePath, storePassword);
        running = true;
        System.out.println("====================================================================");
        System.out.printf(" [BROKER MOM SEGURO] Escuchando en TLS 1.3 puerto %d%n", serverSocket.getLocalPort());
        System.out.println(" Seguridad activa: TLS 1.3 + Auth Token + ACL por tópico + HMAC-SHA256");
        System.out.printf(" Bitácora persistente: %s%n", journalPath);
        System.out.println("====================================================================");

        clientPool.submit(() -> {
            while (running) {
                try {
                    SSLSocket client = (SSLSocket) serverSocket.accept();
                    clientPool.submit(() -> manejarCliente(client));
                } catch (IOException e) {
                    if (running) {
                        System.err.println("[BROKER][ERROR] Error aceptando conexión TLS: " + e.getMessage());
                    }
                }
            }
        });
    }

    private void manejarCliente(SSLSocket socket) {
        try {
            socket.startHandshake();
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            BufferedWriter out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));

            String firstLine = in.readLine();
            if (firstLine == null || firstLine.isBlank()) {
                socket.close();
                return;
            }
            EventoEnvelope msg = JsonUtil.fromJson(firstLine, EventoEnvelope.class);
            if (msg == null || msg.getAccion() == null) {
                socket.close();
                return;
            }

            switch (msg.getAccion().toUpperCase()) {
                case "SUBSCRIBE" -> registrarSuscriptor(msg, socket, in, out);
                case "PUBLISH" -> {
                    procesarPublicacion(msg, out);
                    socket.close();
                }
                case "PING" -> {
                    EventoEnvelope pong = new EventoEnvelope();
                    pong.setAccion("PONG");
                    pong.setTimestamp(Instant.now().toString());
                    out.write(JsonUtil.toJson(pong));
                    out.newLine();
                    out.flush();
                    socket.close();
                }
                default -> socket.close();
            }
        } catch (IOException e) {
            System.err.printf("[BROKER][SEGURIDAD] Handshake/sesión TLS rechazada (%s): %s%n",
                    socket.getRemoteSocketAddress(), e.getMessage());
            try { socket.close(); } catch (IOException ignored) {}
        }
    }

    private boolean tienePermiso(Map<String, Set<String>> acl, String token, String topico) {
        if (token == null || topico == null) return false;
        for (Map.Entry<String, Set<String>> entry : acl.entrySet()) {
            if (CryptoUtil.constantTimeEquals(entry.getKey(), token)) {
                return entry.getValue().contains(topico);
            }
        }
        return false;
    }

    private void enviarAuthError(BufferedWriter out, String topico, String detalle) throws IOException {
        EventoEnvelope err = new EventoEnvelope();
        err.setAccion("AUTH_ERROR");
        err.setTopico(topico);
        err.setEstado("DENIED");
        err.setDetalleError(detalle);
        err.setTimestamp(Instant.now().toString());
        out.write(JsonUtil.toJson(err));
        out.newLine();
        out.flush();
    }

    private void registrarSuscriptor(EventoEnvelope msg, SSLSocket socket, BufferedReader in, BufferedWriter out) throws IOException {
        String topico = msg.getTopico();
        String clienteId = msg.getClienteId() != null ? msg.getClienteId() : socket.getRemoteSocketAddress().toString();

        if (!tienePermiso(aclSubscribe, msg.getAuthToken(), topico)) {
            System.err.printf("[BROKER][ACL-DENIED] Suscripción bloqueada: cliente='%s' tópico='%s'%n", clienteId, topico);
            enviarAuthError(out, topico, "Token inválido o sin permiso ACL de SUBSCRIBE en tópico " + topico);
            socket.close();
            return;
        }

        SuscriptorConexion sub = new SuscriptorConexion(clienteId, socket, out);
        suscripciones.computeIfAbsent(topico, k -> new CopyOnWriteArrayList<>()).add(sub);

        EventoEnvelope ack = new EventoEnvelope();
        ack.setAccion("SUB_ACK");
        ack.setTopico(topico);
        ack.setEstado("OK");
        ack.setTimestamp(Instant.now().toString());
        sub.enviar(JsonUtil.toJson(ack));

        System.out.printf("[BROKER][%s] + Suscriptor autorizado: '%s' -> '%s' (total: %d)%n",
                socket.getSession().getProtocol(), clienteId, topico, suscripciones.get(topico).size());

        try {
            while (running && in.readLine() != null) {
                // Keep-alive
            }
        } catch (IOException ignored) {
        } finally {
            List<SuscriptorConexion> lista = suscripciones.get(topico);
            if (lista != null) lista.remove(sub);
            try { socket.close(); } catch (IOException ignored) {}
            System.out.printf("[BROKER] - Suscriptor desconectado: '%s' de '%s'%n", clienteId, topico);
        }
    }

    private void procesarPublicacion(EventoEnvelope msg, BufferedWriter out) throws IOException {
        String topico = msg.getTopico();

        if (!tienePermiso(aclPublish, msg.getAuthToken(), topico)) {
            System.err.printf("[BROKER][ACL-DENIED] Publicación bloqueada: origen='%s' tópico='%s'%n", msg.getOrigen(), topico);
            enviarAuthError(out, topico, "Token inválido o sin permiso ACL de PUBLISH en tópico " + topico);
            return;
        }

        boolean hmacValido = CryptoUtil.verifyHmacHex(
                topico + "|" + msg.getPayloadJson(), msg.getHmacFirma(), SecurityConfig.MOM_HMAC_SECRET);
        if (!hmacValido) {
            System.err.printf("[BROKER][HMAC-DENIED] Firma HMAC-SHA256 inválida en PUBLISH a '%s' desde '%s'%n",
                    topico, msg.getOrigen());
            enviarAuthError(out, topico, "Firma de integridad HMAC-SHA256 inválida");
            return;
        }

        long seq = totalEventosPublicados.incrementAndGet();
        // Sanitizar token antes de persistir en bitácora
        EventoEnvelope paraBitacora = new EventoEnvelope();
        paraBitacora.setAccion("EVENT");
        paraBitacora.setEventoId(msg.getEventoId());
        paraBitacora.setTopico(topico);
        paraBitacora.setOrigen(msg.getOrigen());
        paraBitacora.setTimestamp(msg.getTimestamp());
        paraBitacora.setPayloadJson(msg.getPayloadJson());
        paraBitacora.setHmacFirma(msg.getHmacFirma());
        persistirEnBitacora(paraBitacora);

        String salidaJson = JsonUtil.toJson(paraBitacora);
        List<SuscriptorConexion> lista = suscripciones.getOrDefault(topico, new CopyOnWriteArrayList<>());
        int notificados = 0;
        for (SuscriptorConexion sub : lista) {
            notificados++;
            dispatchPool.submit(() -> {
                if (!sub.enviar(salidaJson)) {
                    lista.remove(sub);
                }
            });
        }

        System.out.printf("[BROKER][TLS+ACL+HMAC] #%d PUBLISH '%s' origen='%s' -> %d suscriptor(es)%n",
                seq, topico, msg.getOrigen(), notificados);

        EventoEnvelope ack = new EventoEnvelope();
        ack.setAccion("PUB_ACK");
        ack.setEventoId(msg.getEventoId());
        ack.setTopico(topico);
        ack.setEstado("OK");
        ack.setSuscriptoresNotificados(notificados);
        ack.setTimestamp(Instant.now().toString());
        out.write(JsonUtil.toJson(ack));
        out.newLine();
        out.flush();
    }

    private synchronized void persistirEnBitacora(EventoEnvelope msg) {
        if (journalPath == null) return;
        try {
            Files.writeString(journalPath, JsonUtil.toJson(msg) + System.lineSeparator(),
                    StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            System.err.println("[BROKER][WARN] Error escribiendo bitácora: " + e.getMessage());
        }
    }

    public int getPort() {
        return serverSocket != null ? serverSocket.getLocalPort() : port;
    }

    public int contarSuscriptores(String topico) {
        List<SuscriptorConexion> lista = suscripciones.get(topico);
        return lista != null ? lista.size() : 0;
    }

    @Override
    public void close() {
        running = false;
        try { if (serverSocket != null) serverSocket.close(); } catch (IOException ignored) {}
        for (List<SuscriptorConexion> lista : suscripciones.values()) {
            for (SuscriptorConexion sub : lista) {
                try { sub.socket.close(); } catch (IOException ignored) {}
            }
        }
        suscripciones.clear();
        clientPool.shutdownNow();
        dispatchPool.shutdownNow();
    }
}
