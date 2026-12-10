package mx.itson.invernaderos.common.messaging;

import mx.itson.invernaderos.common.events.EventoEnvelope;
import mx.itson.invernaderos.common.events.IPublicadorEventos;
import mx.itson.invernaderos.common.events.ISuscriptorEventos;
import mx.itson.invernaderos.common.security.CryptoUtil;
import mx.itson.invernaderos.common.security.SecurityConfig;
import mx.itson.invernaderos.common.security.TlsContextFactory;

import javax.net.ssl.SSLSocket;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Cliente distribuido SEGURO del Bus de Eventos (TLS 1.3 + Auth Token + Firma HMAC-SHA256).
 */
public class BrokerTcpClient implements IPublicadorEventos, ISuscriptorEventos, AutoCloseable {
    private final String host;
    private final int port;
    private final Path truststorePath;
    private final String storePassword;
    private final String defaultAuthToken;
    private final Map<String, String> tokenPorCliente = new ConcurrentHashMap<>();
    private final ExecutorService listenerPool = Executors.newCachedThreadPool();
    private final List<SSLSocket> activeSubSockets = new ArrayList<>();
    private volatile boolean closed = false;

    public BrokerTcpClient(String host, int port, String defaultAuthToken) {
        this(host, port, SecurityConfig.resolveCertPath(SecurityConfig.TRUSTSTORE_PATH),
                SecurityConfig.requireStorePassword(), defaultAuthToken);
    }

    public BrokerTcpClient(String host, int port, Path truststorePath, String storePassword, String defaultAuthToken) {
        this.host = host;
        this.port = port;
        this.truststorePath = truststorePath;
        this.storePassword = storePassword;
        this.defaultAuthToken = defaultAuthToken;
    }

    public void registrarTokenModulo(String clienteOOrigen, String token) {
        tokenPorCliente.put(clienteOOrigen, token);
    }

    private String resolverToken(String clienteOOrigen) {
        return tokenPorCliente.getOrDefault(clienteOOrigen, defaultAuthToken);
    }

    @Override
    public void publicar(String topico, String origen, Object payload) {
        String payloadJson = JsonUtil.toJson(payload);
        String hmac = CryptoUtil.hmacSha256Hex(topico + "|" + payloadJson, SecurityConfig.MOM_HMAC_SECRET);
        EventoEnvelope env = EventoEnvelope.crearPublicacion(topico, origen, payloadJson, resolverToken(origen), hmac);

        try (SSLSocket socket = TlsContextFactory.createClientSocket(host, port, truststorePath, storePassword);
             BufferedWriter out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
             BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {

            socket.setSoTimeout(5000);
            out.write(JsonUtil.toJson(env));
            out.newLine();
            out.flush();

            String ackLine = in.readLine();
            if (ackLine != null) {
                EventoEnvelope ack = JsonUtil.fromJson(ackLine, EventoEnvelope.class);
                if ("AUTH_ERROR".equals(ack.getAccion())) {
                    System.err.printf("[MOM-PUB][SEGURIDAD] Publicación rechazada en '%s': %s%n",
                            topico, ack.getDetalleError());
                    throw new SecurityException("Broker rechazó publicación: " + ack.getDetalleError());
                }
                System.out.printf("[MOM-PUB][TLS+HMAC] Publicado en '%s' (id=%s, %s) -> ACK: %d suscriptores%n",
                        topico, env.getEventoId().substring(0, 8), socket.getSession().getProtocol(),
                        ack.getSuscriptoresNotificados() != null ? ack.getSuscriptoresNotificados() : 0);
            }
        } catch (SecurityException se) {
            throw se;
        } catch (Exception e) {
            System.err.printf("[MOM-PUB][ERROR] No se pudo publicar en '%s' (%s:%d): %s%n",
                    topico, host, port, e.getMessage());
        }
    }

    @Override
    public void suscribir(String topico, String clienteId, Consumer<EventoEnvelope> manejador) {
        listenerPool.submit(() -> {
            while (!closed) {
                try (SSLSocket socket = TlsContextFactory.createClientSocket(host, port, truststorePath, storePassword);
                     BufferedWriter out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
                     BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))) {

                    synchronized (activeSubSockets) {
                        activeSubSockets.add(socket);
                    }
                    EventoEnvelope sub = EventoEnvelope.crearSuscripcion(topico, clienteId, resolverToken(clienteId));
                    out.write(JsonUtil.toJson(sub));
                    out.newLine();
                    out.flush();

                    String line;
                    while (!closed && (line = in.readLine()) != null) {
                        EventoEnvelope msg = JsonUtil.fromJson(line, EventoEnvelope.class);
                        if ("SUB_ACK".equals(msg.getAccion())) {
                            System.out.printf("[MOM-SUB][%s] Cliente '%s' suscrito y autenticado en '%s'%n",
                                    socket.getSession().getProtocol(), clienteId, topico);
                        } else if ("AUTH_ERROR".equals(msg.getAccion())) {
                            System.err.printf("[MOM-SUB][SEGURIDAD] Suscripción denegada para '%s' en '%s': %s%n",
                                    clienteId, topico, msg.getDetalleError());
                            return; // No reintentar si ACL denegó permiso
                        } else if ("EVENT".equals(msg.getAccion())) {
                            boolean firmaOk = CryptoUtil.verifyHmacHex(
                                    msg.getTopico() + "|" + msg.getPayloadJson(),
                                    msg.getHmacFirma(),
                                    SecurityConfig.MOM_HMAC_SECRET);
                            if (!firmaOk) {
                                System.err.printf("[MOM-SUB][SEGURIDAD] Evento con firma HMAC inválida descartado en '%s'%n", clienteId);
                                continue;
                            }
                            try {
                                manejador.accept(msg);
                            } catch (Exception ex) {
                                System.err.printf("[MOM-SUB][ERROR] Error procesando evento en '%s': %s%n",
                                        clienteId, ex.getMessage());
                            }
                        }
                    }
                } catch (Exception e) {
                    if (!closed) {
                        System.err.printf("[MOM-SUB] Reconectando '%s' vía TLS a %s:%d en 2s... (%s)%n",
                                clienteId, host, port, e.getMessage());
                        try {
                            Thread.sleep(2000);
                        } catch (InterruptedException ie) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                }
            }
        });
    }

    @Override
    public void close() {
        closed = true;
        synchronized (activeSubSockets) {
            for (SSLSocket s : activeSubSockets) {
                try { s.close(); } catch (IOException ignored) {}
            }
            activeSubSockets.clear();
        }
        listenerPool.shutdownNow();
    }
}
