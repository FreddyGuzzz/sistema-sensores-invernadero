package mx.itson.invernaderos.plataforma.ingesta;

import mx.itson.invernaderos.common.domain.Medicion;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/**
 * Adapter Fabricante A - AgroSense (Hardware Industrial).
 * Formato binario Big-Endian:
 * [0x01][lenId:1B][sensorId:lenId B UTF-8][tempC:4B float][hum%:4B float][epochMs:8B long]
 */
public class DecodificadorAgroSense implements IDecodificador {
    public static final byte CODIGO = 0x01;

    @Override
    public byte getCodigoFabricante() {
        return CODIGO;
    }

    @Override
    public String getNombreFabricante() {
        return "AgroSense";
    }

    @Override
    public Medicion decodificar(byte[] trama) {
        ByteBuffer buf = ByteBuffer.wrap(trama).order(ByteOrder.BIG_ENDIAN);
        byte codigo = buf.get();
        if (codigo != CODIGO) {
            throw new IllegalArgumentException("Código inválido para AgroSense: " + codigo);
        }
        int lenId = Byte.toUnsignedInt(buf.get());
        byte[] idBytes = new byte[lenId];
        buf.get(idBytes);
        String sensorId = new String(idBytes, StandardCharsets.UTF_8);
        float temp = buf.getFloat();
        float hum = buf.getFloat();
        long epochMs = buf.getLong();

        return new Medicion(
                sensorId,
                Instant.ofEpochMilli(epochMs).toString(),
                Math.round(temp * 100.0) / 100.0,
                Math.round(hum * 100.0) / 100.0,
                getNombreFabricante()
        );
    }
}
