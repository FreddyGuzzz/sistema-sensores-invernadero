package mx.itson.invernaderos.plataforma.ingesta;

import mx.itson.invernaderos.common.domain.Medicion;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class DecodificadoresIngestaTest {

    @Test
    void decodificaLasTresMarcasYRechazaChecksumCorrupto() {
        DecodificadorFactory factory = new DecodificadorFactory();

        // 1. AgroSense (0x01 Big-Endian Float32)
        byte[] idB = "AGRO-01".getBytes(StandardCharsets.UTF_8);
        ByteBuffer b1 = ByteBuffer.allocate(2 + idB.length + 16).order(ByteOrder.BIG_ENDIAN);
        b1.put((byte) 0x01).put((byte) idB.length).put(idB).putFloat(28.5f).putFloat(64.2f).putLong(1700000000000L);
        Medicion m1 = factory.obtenerDecodificador((byte) 0x01).decodificar(b1.array());
        assertEquals("AGRO-01", m1.getSensorId());
        assertEquals(28.5, m1.getTemperatura(), 0.05);
        assertEquals(64.2, m1.getHumedad(), 0.05);

        // 2. ESP32Custom (0x02 Little-Endian Int16 x100)
        ByteBuffer b2 = ByteBuffer.allocate(7).order(ByteOrder.LITTLE_ENDIAN);
        b2.put((byte) 0x02).putShort((short) 2).putShort((short) 2475).putShort((short) 7150);
        Medicion m2 = factory.obtenerDecodificador((byte) 0x02).decodificar(b2.array());
        assertEquals("ESP32-02", m2.getSensorId());
        assertEquals(24.75, m2.getTemperatura(), 0.01);
        assertEquals(71.50, m2.getHumedad(), 0.01);

        // 3. GreenTechPro (0x03 Fahrenheit x10 + XOR checksum) -> 77.0 F = 25.0 C
        ByteBuffer b3 = ByteBuffer.allocate(10).order(ByteOrder.BIG_ENDIAN);
        b3.put((byte) 0x03).put("GT01".getBytes(StandardCharsets.US_ASCII)).putShort((short) 770).putShort((short) 580);
        byte[] arr3 = b3.array();
        byte xor = 0;
        for (int i = 0; i < 9; i++) xor ^= arr3[i];
        arr3[9] = xor;
        Medicion m3 = factory.obtenerDecodificador((byte) 0x03).decodificar(arr3);
        assertEquals("GT01", m3.getSensorId());
        assertEquals(25.0, m3.getTemperatura(), 0.05);
        assertEquals(58.0, m3.getHumedad(), 0.05);

        // Checksum dañado debe lanzar excepcion
        arr3[9] ^= (byte) 0xFF;
        assertThrows(IllegalArgumentException.class, () ->
                factory.obtenerDecodificador((byte) 0x03).decodificar(arr3));
    }
}
