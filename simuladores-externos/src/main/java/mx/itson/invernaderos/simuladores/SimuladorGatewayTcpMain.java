package mx.itson.invernaderos.simuladores;

import mx.itson.invernaderos.common.security.CryptoUtil;
import mx.itson.invernaderos.common.security.SecurityConfig;
import mx.itson.invernaderos.common.security.TlsContextFactory;

import javax.net.ssl.SSLSocket;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Random;
import java.util.Scanner;

/**
 * Simulador SEGURO del Nodo Externo: Gateway TCP/TLS (Dispositivo de campo).
 * - Se conecta por TLS 1.3 validando certificado del servidor mediante truststore.p12.
 * - Realiza handshake de autenticación de dispositivo (gatewayId + deviceSecret).
 * - Firma cada trama binaria con HMAC-SHA256 (32 bytes) antes de enviarla.
 */
public class SimuladorGatewayTcpMain {
    private static final Random RNG = new Random();

    public static void main(String[] args) throws Exception {
        String host = args.length > 0 ? args[0] : "localhost";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 5000;
        boolean interactivo = args.length > 2 && "--interactive".equalsIgnoreCase(args[2]);

        Path clientKeystore = SecurityConfig.resolveCertPath(SecurityConfig.GATEWAY_KEYSTORE_PATH);
        Path truststore = SecurityConfig.resolveCertPath(SecurityConfig.TRUSTSTORE_PATH);

        System.out.println("====================================================================");
        System.out.printf(" [GATEWAY TCP/mTLS EXTERNO] Conectando vía mTLS 1.3 a %s:%d%n", host, port);
        System.out.println(" Seguridad: mTLS 1.3 (Cert X.509 Cliente) + Auth Gateway + HMAC-SHA256");
        System.out.println("====================================================================");

        try (SSLSocket socket = TlsContextFactory.createMutualTlsClientSocket(
                     host, port, clientKeystore, truststore, SecurityConfig.requireStorePassword());
             DataOutputStream out = new DataOutputStream(socket.getOutputStream());
             DataInputStream in = new DataInputStream(socket.getInputStream())) {

            System.out.printf("[GATEWAY] Canal cifrado establecido (%s / %s)%n",
                    socket.getSession().getProtocol(), socket.getSession().getCipherSuite());

            // Handshake de autenticación de Gateway
            byte authResp = autenticarGateway(out, in, SecurityConfig.GATEWAY_ID, SecurityConfig.GATEWAY_SECRET);
            if (authResp != 0x06) {
                System.err.printf("[GATEWAY][ERROR] Autenticación rechazada por servidor (0x%02X)%n", authResp);
                return;
            }
            System.out.println("[GATEWAY] Dispositivo autenticado exitosamente (ACK 0x06).");

            if (interactivo) {
                ejecutarModoInteractivo(out, in);
            } else {
                ejecutarModoAutomatico(out, in);
            }
        }
    }

    public static byte autenticarGateway(DataOutputStream out, DataInputStream in,
                                         String gatewayId, String secret) throws IOException {
        byte[] idB = gatewayId.getBytes(StandardCharsets.UTF_8);
        byte[] secB = secret.getBytes(StandardCharsets.UTF_8);
        out.writeByte(idB.length);
        out.write(idB);
        out.writeByte(secB.length);
        out.write(secB);
        out.flush();
        return in.readByte();
    }

    private static void ejecutarModoAutomatico(DataOutputStream out, DataInputStream in) throws Exception {
        int ciclo = 1;
        while (true) {
            System.out.printf("%n--- Ciclo seguro de transmisión #%d ---%n", ciclo);
            boolean forzarAlarma = (ciclo % 3 == 0);

            float tempAgro = forzarAlarma ? 37.8f : (24.0f + RNG.nextFloat() * 7.0f);
            float humAgro = 55.0f + RNG.nextFloat() * 15.0f;
            enviarTramaFirmada(out, in, "AgroSense (0x01)", crearTramaAgroSense("AGRO-01", tempAgro, humAgro), false);
            Thread.sleep(1000);

            double tempEsp = 23.0 + RNG.nextDouble() * 6.0;
            double humEsp = forzarAlarma ? 86.45 : (58.0 + RNG.nextDouble() * 14.0);
            enviarTramaFirmada(out, in, "ESP32Custom (0x02)", crearTramaEsp32(2, tempEsp, humEsp), false);
            Thread.sleep(1000);

            double tempGtF = forzarAlarma ? 97.5 : (75.0 + RNG.nextDouble() * 10.0);
            double humGt = 60.0 + RNG.nextDouble() * 12.0;
            enviarTramaFirmada(out, in, "GreenTechPro (0x03)", crearTramaGreenTech("GT01", tempGtF, humGt), false);

            ciclo++;
            Thread.sleep(3000);
        }
    }

    private static void ejecutarModoInteractivo(DataOutputStream out, DataInputStream in) throws IOException {
        Scanner sc = new Scanner(System.in);
        while (true) {
            System.out.println("\nElige una trama binaria (TLS 1.3 + HMAC-SHA256):");
            System.out.println("  1) AgroSense normal (26.5°C, 62%)");
            System.out.println("  2) AgroSense ALARMA calor (38.5°C > 35°C)");
            System.out.println("  3) ESP32Custom ALARMA humedad (87.2% > 80%)");
            System.out.println("  4) GreenTechPro Fahrenheit ALARMA (98.6°F = 37.0°C > 34°C)");
            System.out.println("  5) ATAQUE: Trama con firma HMAC-SHA256 manipulada -> espera NAK 0x15");
            System.out.println("  6) Trama GreenTech con checksum XOR corrupto -> espera NAK 0x15");
            System.out.println("  0) Salir");
            System.out.print("> ");
            String op = sc.nextLine().trim();
            switch (op) {
                case "1" -> enviarTramaFirmada(out, in, "AgroSense", crearTramaAgroSense("AGRO-01", 26.5f, 62.0f), false);
                case "2" -> enviarTramaFirmada(out, in, "AgroSense", crearTramaAgroSense("AGRO-01", 38.5f, 58.0f), false);
                case "3" -> enviarTramaFirmada(out, in, "ESP32Custom", crearTramaEsp32(2, 27.1, 87.2), false);
                case "4" -> enviarTramaFirmada(out, in, "GreenTechPro", crearTramaGreenTech("GT01", 98.6, 64.5), false);
                case "5" -> enviarTramaFirmada(out, in, "ATAQUE HMAC ALTERADO", crearTramaAgroSense("AGRO-01", 99.0f, 10.0f), true);
                case "6" -> {
                    byte[] corrupta = crearTramaGreenTech("GT01", 80.0, 50.0);
                    corrupta[corrupta.length - 1] ^= 0xFF;
                    enviarTramaFirmada(out, in, "GreenTech (XOR corrupto)", corrupta, false);
                }
                case "0" -> { return; }
                default -> System.out.println("Opción no reconocida.");
            }
        }
    }

    public static byte enviarTramaFirmada(DataOutputStream out, DataInputStream in,
                                          String etiqueta, byte[] trama, boolean corromperHmac) throws IOException {
        byte[] hmac = CryptoUtil.hmacSha256Bytes(trama, SecurityConfig.GATEWAY_SECRET);
        if (corromperHmac) {
            hmac[0] ^= 0xFF;
        }
        out.writeShort(trama.length);
        out.write(trama);
        out.write(hmac);
        out.flush();

        byte ack = in.readByte();
        String estado = (ack == 0x06) ? "ACK (0x06 - ACEPTADA)" : String.format("NAK (0x%02X - RECHAZADA)", ack);
        System.out.printf("[GATEWAY -> TLS] %-25s | %2dB + 32B HMAC | Respuesta: %s%n", etiqueta, trama.length, estado);
        return ack;
    }

    public static byte[] crearTramaAgroSense(String sensorId, float tempC, float humPct) {
        byte[] idBytes = sensorId.getBytes(StandardCharsets.UTF_8);
        ByteBuffer buf = ByteBuffer.allocate(1 + 1 + idBytes.length + 4 + 4 + 8).order(ByteOrder.BIG_ENDIAN);
        buf.put((byte) 0x01);
        buf.put((byte) idBytes.length);
        buf.put(idBytes);
        buf.putFloat(tempC);
        buf.putFloat(humPct);
        buf.putLong(System.currentTimeMillis());
        return buf.array();
    }

    public static byte[] crearTramaEsp32(int sensorNum, double tempC, double humPct) {
        ByteBuffer buf = ByteBuffer.allocate(7).order(ByteOrder.LITTLE_ENDIAN);
        buf.put((byte) 0x02);
        buf.putShort((short) sensorNum);
        buf.putShort((short) Math.round(tempC * 100.0));
        buf.putShort((short) Math.round(humPct * 100.0));
        return buf.array();
    }

    public static byte[] crearTramaGreenTech(String code4, double tempF, double humPct) {
        String padded = String.format("%-4s", code4).substring(0, 4);
        ByteBuffer buf = ByteBuffer.allocate(10).order(ByteOrder.BIG_ENDIAN);
        buf.put((byte) 0x03);
        buf.put(padded.getBytes(StandardCharsets.US_ASCII));
        buf.putShort((short) Math.round(tempF * 10.0));
        buf.putShort((short) Math.round(humPct * 10.0));
        byte[] arr = buf.array();
        byte xor = 0;
        for (int i = 0; i < arr.length - 1; i++) xor ^= arr[i];
        arr[arr.length - 1] = xor;
        return arr;
    }
}
