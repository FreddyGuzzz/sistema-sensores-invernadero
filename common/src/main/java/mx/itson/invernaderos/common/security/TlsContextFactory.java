package mx.itson.invernaderos.common.security;

import javax.net.ssl.*;
import java.io.FileInputStream;
import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.file.Path;
import java.security.KeyStore;
import java.time.Duration;

/**
 * Fábrica centralizada de contextos TLS 1.3 (SSLServerSocket, SSLSocket y HttpClient HTTPS)
 * usando almacenes PKCS12 estándar de Java.
 */
public final class TlsContextFactory {
    private static final String[] ENABLED_PROTOCOLS = new String[]{"TLSv1.3", "TLSv1.2"};

    private TlsContextFactory() {
    }

    public static SSLContext createServerContext(Path keystorePath, String password) throws Exception {
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (FileInputStream fis = new FileInputStream(keystorePath.toFile())) {
            ks.load(fis, password.toCharArray());
        }
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(ks, password.toCharArray());

        SSLContext ctx = SSLContext.getInstance("TLSv1.3");
        ctx.init(kmf.getKeyManagers(), null, null);
        return ctx;
    }

    public static SSLContext createClientContext(Path truststorePath, String password) throws Exception {
        KeyStore ts = KeyStore.getInstance("PKCS12");
        try (FileInputStream fis = new FileInputStream(truststorePath.toFile())) {
            ts.load(fis, password.toCharArray());
        }
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(ts);

        SSLContext ctx = SSLContext.getInstance("TLSv1.3");
        ctx.init(null, tmf.getTrustManagers(), null);
        return ctx;
    }

    public static SSLServerSocket createServerSocket(int port, Path keystorePath, String password) throws Exception {
        SSLContext ctx = createServerContext(keystorePath, password);
        SSLServerSocket server = (SSLServerSocket) ctx.getServerSocketFactory().createServerSocket(port);
        server.setEnabledProtocols(ENABLED_PROTOCOLS);
        return server;
    }

    public static SSLSocket createClientSocket(String host, int port, Path truststorePath, String password) throws Exception {
        SSLContext ctx = createClientContext(truststorePath, password);
        SSLSocket socket = (SSLSocket) ctx.getSocketFactory().createSocket(host, port);
        socket.setEnabledProtocols(ENABLED_PROTOCOLS);
        socket.startHandshake();
        return socket;
    }

    public static SSLServerSocket createMutualTlsServerSocket(int port, Path keystorePath, Path truststorePath, String password) throws Exception {
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (FileInputStream fis = new FileInputStream(keystorePath.toFile())) {
            ks.load(fis, password.toCharArray());
        }
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(ks, password.toCharArray());

        KeyStore ts = KeyStore.getInstance("PKCS12");
        try (FileInputStream fis = new FileInputStream(truststorePath.toFile())) {
            ts.load(fis, password.toCharArray());
        }
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(ts);

        SSLContext ctx = SSLContext.getInstance("TLSv1.3");
        ctx.init(kmf.getKeyManagers(), tmf.getTrustManagers(), null);
        SSLServerSocket server = (SSLServerSocket) ctx.getServerSocketFactory().createServerSocket(port);
        server.setEnabledProtocols(ENABLED_PROTOCOLS);
        server.setNeedClientAuth(true); // mTLS obligatorio: el Gateway debe presentar certificado X.509 válido
        return server;
    }

    public static SSLSocket createMutualTlsClientSocket(String host, int port, Path clientKeystorePath,
                                                        Path truststorePath, String password) throws Exception {
        KeyStore ks = KeyStore.getInstance("PKCS12");
        try (FileInputStream fis = new FileInputStream(clientKeystorePath.toFile())) {
            ks.load(fis, password.toCharArray());
        }
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(ks, password.toCharArray());

        KeyStore ts = KeyStore.getInstance("PKCS12");
        try (FileInputStream fis = new FileInputStream(truststorePath.toFile())) {
            ts.load(fis, password.toCharArray());
        }
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(ts);

        SSLContext ctx = SSLContext.getInstance("TLSv1.3");
        ctx.init(kmf.getKeyManagers(), tmf.getTrustManagers(), null);
        SSLSocket socket = (SSLSocket) ctx.getSocketFactory().createSocket(host, port);
        socket.setEnabledProtocols(ENABLED_PROTOCOLS);
        socket.startHandshake();
        return socket;
    }

    public static HttpClient createHttpsClient(Path truststorePath, String password) throws Exception {
        SSLContext ctx = createClientContext(truststorePath, password);
        return HttpClient.newBuilder()
                .sslContext(ctx)
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    public static void configureSocketTimeout(SSLSocket socket, int timeoutMs) throws IOException {
        socket.setSoTimeout(timeoutMs);
    }
}
