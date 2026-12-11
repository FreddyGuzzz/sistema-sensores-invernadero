package mx.itson.invernaderos.plataforma.ingesta;

import mx.itson.invernaderos.common.domain.Medicion;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Instant;

/**
 * Adapter Fabricante B - ESP32Custom (Microcontrolador compacto).
 * Formato binario Little-Endian de 7 bytes:
 * [0x02][sensorNum:2B uint16 LE][temp*100:2B int16 LE][hum*100:2B uint16 LE]
 */
public class DecodificadorESP32Custom implements IDecodificador {
    public static final byte CODIGO = 0x02;

    @Override
    public byte getCodigoFabricante() {
        return CODIGO;
    }

    @Override
    public String getNombreFabricante() {
        return "ESP32Custom";
    }

    @Override
    public Medicion decodificar(byte[] trama) {
        if (trama.length != 7) {
            throw new IllegalArgumentException("Longitud inválida para ESP32Custom (esperado 7 bytes): " + trama.length);
        }
        ByteBuffer buf = ByteBuffer.wrap(trama).order(ByteOrder.LITTLE_ENDIAN);
        byte codigo = buf.get();
        if (codigo != CODIGO) {
            throw new IllegalArgumentException("Código inválido para ESP32Custom: " + codigo);
        }
        int sensorNum = Short.toUnsignedInt(buf.getShort());
        short tempRaw = buf.getShort();
        int humRaw = Short.toUnsignedInt(buf.getShort());

        String sensorId = String.format("ESP32-%02d", sensorNum);
        double tempC = tempRaw / 100.0;
        double humPct = humRaw / 100.0;

        return new Medicion(
                sensorId,
                Instant.now().toString(),
                Math.round(tempC * 100.0) / 100.0,
                Math.round(humPct * 100.0) / 100.0,
                getNombreFabricante()
        );
    }
}
