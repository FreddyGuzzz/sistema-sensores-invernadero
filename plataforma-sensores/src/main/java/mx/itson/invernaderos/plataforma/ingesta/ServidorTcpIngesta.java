package mx.itson.invernaderos.plataforma.ingesta;

import mx.itson.invernaderos.common.domain.Medicion;
import mx.itson.invernaderos.common.events.EventoMedicionRecibida;
import mx.itson.invernaderos.common.events.IPublicadorEventos;
import mx.itson.invernaderos.common.events.Topicos;
import mx.itson.invernaderos.common.security.CryptoUtil;
import mx.itson.invernaderos.common.security.SecurityConfig;
import mx.itson.invernaderos.common.security.TlsContextFactory;

import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Predicate;

/**
 * Módulo de Ingesta de Datos SEGURO - Servidor TCP/TLS Binario.
 * Seguridad aplicada al canal abierto :5000:
 *  1) Cifrado TLS 1.3 (SSLServerSocket PKCS12) contra eavesdropping/sniffing.
 *  2) Handshake de autenticación de Gateway (gatewayId + secreto en tiempo constante).
 *  3) Firma HMAC-SHA256 (32 bytes) en cada trama binaria para integridad y autenticidad.
 */
public class ServidorTcpIngesta implements AutoCloseable {
    public static final byte ACK = 0x06;
    public static final byte NAK = 0x15;
    public static final byte AUTH_DENIED = 0x18;

    private final int port;
    private final DecodificadorFactory factory;
    private final IPublicadorEventos publicador;
    private final Path keystorePath;
    private final Path truststorePath;
    private final String storePassword;
    private final Predicate<String> sensorActivoCheck;
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private SSLServerSocket serverSocket;
    private volatile boolean running = false;

    public ServidorTcpIngesta(int port, DecodificadorFactory factory, IPublicadorEventos publicador) {
        this(port, factory, publicador,
                SecurityConfig.resolveCertPath(SecurityConfig.KEYSTORE_PATH),
                SecurityConfig.resolveCertPath(SecurityConfig.TRUSTSTORE_PATH),
                SecurityConfig.requireStorePassword(),
                id -> true);
    }

    public ServidorTcpIngesta(int port, DecodificadorFactory factory, IPublicadorEventos publicador,
                              Predicate<String> sensorActivoCheck) {
        this(port, factory, publicador,
                SecurityConfig.resolveCertPath(SecurityConfig.KEYSTORE_PATH),
                SecurityConfig.resolveCertPath(SecurityConfig.TRUSTSTORE_PATH),
                SecurityConfig.requireStorePassword(),
                sensorActivoCheck);
    }

    public ServidorTcpIngesta(int port, DecodificadorFactory factory, IPublicadorEventos publicador,
                              Path keystorePath, Path truststorePath, String storePassword) {
        this(port, factory, publicador, keystorePath, truststorePath, storePassword, id -> true);
    }

    public ServidorTcpIngesta(int port, DecodificadorFactory factory, IPublicadorEventos publicador,
                              Path keystorePath, Path truststorePath, String storePassword,
                              Predicate<String> sensorActivoCheck) {
        this.port = port;
        this.factory = factory;
        this.publicador = publicador;
        this.keystorePath = keystorePath;
        this.truststorePath = truststorePath;
        this.storePassword = storePassword;
        this.sensorActivoCheck = sensorActivoCheck != null ? sensorActivoCheck : id -> true;
    }

    public void start() throws Exception {
        serverSocket = TlsContextFactory.createMutualTlsServerSocket(port, keystorePath, truststorePath, storePassword);
        running = true;
        System.out.printf("[INGESTA-mTLS] Servidor TCP/mTLS 1.3 binario escuchando en puerto %d (Certificado Cliente + Auth GW + HMAC-SHA256)%n",
                serverSocket.getLocalPort());

        pool.submit(() -> {
            while (running) {
                try {
                    SSLSocket gatewaySocket = (SSLSocket) serverSocket.accept();
                    pool.submit(() -> manejarGateway(gatewaySocket));
                } catch (IOException e) {
                    if (running) {
                        System.err.println("[INGESTA-TLS][ERROR] Error aceptando Gateway: " + e.getMessage());
                    }
                }
            }
        });
    }

    private void manejarGateway(SSLSocket socket) {
        try (socket) {
            socket.startHandshake();
            DataInputStream in = new DataInputStream(socket.getInputStream());
            DataOutputStream out = new DataOutputStream(socket.getOutputStream());

            // 1. Handshake de autenticación de dispositivo Gateway
            int lenGwId = in.readUnsignedByte();
            byte[] gwIdBytes = new byte[lenGwId];
            in.readFully(gwIdBytes);
            String gatewayId = new String(gwIdBytes, StandardCharsets.UTF_8);

            int lenSecret = in.readUnsignedByte();
            byte[] secBytes = new byte[lenSecret];
            in.readFully(secBytes);
            String secret = new String(secBytes, StandardCharsets.UTF_8);

            boolean authOk = CryptoUtil.constantTimeEquals(SecurityConfig.GATEWAY_ID, gatewayId)
                    && CryptoUtil.constantTimeEquals(SecurityConfig.GATEWAY_SECRET, secret);
            if (!authOk) {
                System.err.printf("[INGESTA-TLS][SEGURIDAD] Autenticación de Gateway RECHAZADA: id='%s' desde %s%n",
                        gatewayId, socket.getRemoteSocketAddress());
                out.writeByte(AUTH_DENIED);
                out.flush();
                return;
            }
            out.writeByte(ACK);
            out.flush();
            String clientDn = socket.getSession().getPeerPrincipal().getName();
            System.out.printf("[INGESTA-mTLS][%s] Gateway '%s' autenticado (Cert X.509: %s)%n",
                    socket.getSession().getProtocol(), gatewayId, clientDn);

            // 2. Ciclo de recepción de tramas binarias firmadas: [uint16 len][payload][32B HMAC-SHA256]
            while (running) {
                int longitud = in.readUnsignedShort();
                if (longitud <= 0 || longitud > 4096) {
                    out.writeByte(NAK);
                    out.flush();
                    continue;
                }
                byte[] trama = new byte[longitud];
                in.readFully(trama);
                byte[] hmacRecibido = new byte[32];
                in.readFully(hmacRecibido);

                String hex = toHex(trama);
                if (!CryptoUtil.verifyHmacBytes(trama, hmacRecibido, SecurityConfig.GATEWAY_SECRET)) {
                    System.err.printf("[INGESTA-TLS][SEGURIDAD] Firma HMAC-SHA256 INVÁLIDA en trama [%s] -> NAK%n", hex);
                    out.writeByte(NAK);
                    out.flush();
                    continue;
                }

                try {
                    IDecodificador decodificador = factory.obtenerDecodificador(trama[0]);
                    Medicion medicion = decodificador.decodificar(trama);

                    if (!sensorActivoCheck.test(medicion.getSensorId())) {
                        System.err.printf("[INGESTA-mTLS] Sensor '%s' desactivado, lectura ignorada%n", medicion.getSensorId());
                        out.writeByte(NAK);
                        out.flush();
                        continue;
                    }

                    if (!medicion.esTemperaturaValida() || !medicion.esHumedadValida()) {
                        System.err.printf("[INGESTA-TLS][WARN] Medición fuera de rango: %s%n", medicion);
                        out.writeByte(NAK);
                        out.flush();
                        continue;
                    }

                    System.out.printf("[INGESTA-TLS] Trama [%s] (%dB, HMAC OK) -> (%s) => %s%n",
                            hex, longitud, decodificador.getNombreFabricante(), medicion);

                    publicador.publicar(
                            Topicos.MEDICION_RECIBIDA,
                            "modulo-ingesta-tcp",
                            new EventoMedicionRecibida(medicion, hex)
                    );

                    out.writeByte(ACK);
                    out.flush();
                } catch (Exception ex) {
                    System.err.printf("[INGESTA-TLS][ERROR] Trama inválida [%s]: %s%n", hex, ex.getMessage());
                    out.writeByte(NAK);
                    out.flush();
                }
            }
        } catch (EOFException eof) {
            System.out.printf("[INGESTA-TLS] Gateway %s cerró la sesión TLS limpiamente.%n", socket.getRemoteSocketAddress());
        } catch (IOException e) {
            if (running) {
                System.err.printf("[INGESTA-TLS][SEGURIDAD] Conexión rechazada o cerrada (%s): %s%n",
                        socket.getRemoteSocketAddress(), e.getMessage());
            }
        }
    }

    public static String toHex(byte[] data) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < data.length; i++) {
            if (i > 0) sb.append(' ');
            sb.append(String.format("%02X", data[i]));
        }
        return sb.toString();
    }

    public int getPort() {
        return serverSocket != null ? serverSocket.getLocalPort() : port;
    }

    @Override
    public void close() {
        running = false;
        try { if (serverSocket != null) serverSocket.close(); } catch (IOException ignored) {}
        pool.shutdownNow();
    }
}
