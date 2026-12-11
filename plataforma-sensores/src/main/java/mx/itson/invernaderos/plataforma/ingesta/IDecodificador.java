package mx.itson.invernaderos.plataforma.ingesta;

import mx.itson.invernaderos.common.domain.Medicion;

/**
 * Interfaz Adapter para traducir tramas binarias específicas
 * de cada fabricante a la entidad normalizada Medicion.
 */
public interface IDecodificador {
    byte getCodigoFabricante();
    String getNombreFabricante();
    Medicion decodificar(byte[] trama);
}
