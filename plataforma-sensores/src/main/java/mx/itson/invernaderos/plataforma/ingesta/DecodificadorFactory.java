package mx.itson.invernaderos.plataforma.ingesta;

import java.util.HashMap;
import java.util.Map;

/**
 * Patrón Factory Method.
 * Selecciona el decodificador/adapter correcto a partir del byte identificador de fabricante.
 * Abierto a extensión para incorporar nuevas marcas sin modificar el Servidor TCP.
 */
public class DecodificadorFactory {
    private final Map<Byte, IDecodificador> registro = new HashMap<>();

    public DecodificadorFactory() {
        registrar(new DecodificadorAgroSense());
        registrar(new DecodificadorESP32Custom());
        registrar(new DecodificadorGreenTechPro());
    }

    public void registrar(IDecodificador decodificador) {
        registro.put(decodificador.getCodigoFabricante(), decodificador);
    }

    public IDecodificador obtenerDecodificador(byte codigoFabricante) {
        IDecodificador dec = registro.get(codigoFabricante);
        if (dec == null) {
            throw new IllegalArgumentException(
                    String.format("Fabricante no soportado: código 0x%02X", codigoFabricante));
        }
        return dec;
    }
}
