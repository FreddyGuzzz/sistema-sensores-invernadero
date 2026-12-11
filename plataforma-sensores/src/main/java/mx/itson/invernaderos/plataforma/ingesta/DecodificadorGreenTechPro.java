package mx.itson.invernaderos.plataforma.ingesta;

import mx.itson.invernaderos.common.domain.Medicion;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/**
 * Adapter Fabricante C - GreenTechPro (Escala Fahrenheit + Checksum XOR).
 * Formato binario Big-Endian de 10 bytes:
 * [0x03][sensorCode:4B ASCII][tempF*10:2B int16 BE][hum*10:2B uint16 BE][checksumXOR:1B]
 */
public class DecodificadorGreenTechPro implements IDecodificador {
    public static final byte CODIGO = 0x03;

    @Override
    public byte getCodigoFabricante() {
        return CODIGO;
    }

    @Override
    public String getNombreFabricante() {
        return "GreenTechPro";
    }

    @Override
    public Medicion decodificar(byte[] trama) {
        if (trama.length != 10) {
            throw new IllegalArgumentException("Longitud inválida para GreenTechPro (esperado 10 bytes): " + trama.length);
        }
        byte xorCalculado = 0;
        for (int i = 0; i < trama.length - 1; i++) {
            xorCalculado ^= trama[i];
        }
        if (xorCalculado != trama[trama.length - 1]) {
            throw new IllegalArgumentException("Checksum XOR inválido en trama GreenTechPro");
        }

        ByteBuffer buf = ByteBuffer.wrap(trama).order(ByteOrder.BIG_ENDIAN);
        byte codigo = buf.get();
        if (codigo != CODIGO) {
            throw new IllegalArgumentException("Código inválido para GreenTechPro: " + codigo);
        }
        byte[] idBytes = new byte[4];
        buf.get(idBytes);
        String sensorId = new String(idBytes, StandardCharsets.US_ASCII).trim();
        double tempF = buf.getShort() / 10.0;
        double humPct = Short.toUnsignedInt(buf.getShort()) / 10.0;

        // Normalización de Fahrenheit a Celsius
        double tempC = (tempF - 32.0) * 5.0 / 9.0;

        return new Medicion(
                sensorId,
                Instant.now().toString(),
                Math.round(tempC * 100.0) / 100.0,
                Math.round(humPct * 100.0) / 100.0,
                getNombreFabricante()
        );
    }
}
