package mx.itson.invernaderos.broker;

import mx.itson.invernaderos.common.events.Topicos;
import mx.itson.invernaderos.common.messaging.BrokerTcpClient;
import mx.itson.invernaderos.common.security.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class BrokerEventosTest {

    @Test
    void enrutaEventosPorTopicoYAplicaAcl(@TempDir Path tempDir) throws Exception {
        String pass = "test-" + UUID.randomUUID();
        Path ks = tempDir.resolve("ks.p12");
        Path ts = tempDir.resolve("ts.p12");
        Path pem = tempDir.resolve("srv.pem");
        runKeytool("keytool", "-genkeypair", "-alias", "srv", "-keyalg", "RSA", "-keysize", "2048",
                "-validity", "1", "-storetype", "PKCS12", "-keystore", ks.toString(), "-storepass", pass,
                "-dname", "CN=localhost,O=Test", "-ext", "SAN=dns:localhost,ip:127.0.0.1");
        runKeytool("keytool", "-exportcert", "-alias", "srv", "-keystore", ks.toString(),
                "-storetype", "PKCS12", "-storepass", pass, "-rfc", "-file", pem.toString());
        runKeytool("keytool", "-importcert", "-noprompt", "-alias", "srv", "-file", pem.toString(),
                "-keystore", ts.toString(), "-storetype", "PKCS12", "-storepass", pass);

        try (BrokerEventosServer broker = new BrokerEventosServer(0, tempDir.resolve("events.jsonl"), ks, pass)) {
            broker.start();
            CountDownLatch latch = new CountDownLatch(1);
            AtomicReference<String> recibido = new AtomicReference<>();

            try (BrokerTcpClient subClient = new BrokerTcpClient("localhost", broker.getPort(), ts, pass, SecurityConfig.TOKEN_PERSISTENCIA);
                 BrokerTcpClient pubClient = new BrokerTcpClient("localhost", broker.getPort(), ts, pass, SecurityConfig.TOKEN_INGESTA)) {

                subClient.suscribir(Topicos.MEDICION_RECIBIDA, "modulo-persistencia", env -> {
                    recibido.set(env.getPayloadJson());
                    latch.countDown();
                });
                long limite = System.currentTimeMillis() + 10_000;
                while (broker.contarSuscriptores(Topicos.MEDICION_RECIBIDA) < 1 && System.currentTimeMillis() < limite) {
                    Thread.sleep(50);
                }
                assertEquals(1, broker.contarSuscriptores(Topicos.MEDICION_RECIBIDA));

                pubClient.publicar(Topicos.MEDICION_RECIBIDA, "modulo-ingesta-tcp", "lectura-ok");
                assertTrue(latch.await(5, TimeUnit.SECONDS), "El suscriptor debio recibir el evento");
                assertTrue(recibido.get().contains("lectura-ok"));

                // Violacion de ACL: TOKEN_INGESTA no puede publicar en alarma.activada
                assertThrows(SecurityException.class, () ->
                        pubClient.publicar(Topicos.ALARMA_ACTIVADA, "modulo-ingesta-tcp", "falsa-alarma"));
            }
        }
    }

    private void runKeytool(String... cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, p.waitFor(), out);
    }
}
