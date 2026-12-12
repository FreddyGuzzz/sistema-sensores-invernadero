package mx.itson.invernaderos.plataforma.persistencia;

import mx.itson.invernaderos.common.domain.Medicion;

import java.util.List;

/**
 * Interfaz Repository para mediciones históricas.
 */
public interface IMedicionRepository {
    Medicion guardar(Medicion medicion);
    List<Medicion> listarRecientes(int limite);
    List<Medicion> buscarPorSensorYRango(String sensorId, String desdeIso, String hastaIso);
    List<Medicion> buscarPorInvernaderoYRango(Long invernaderoId, String desdeIso, String hastaIso);
    List<Medicion> buscarTodasEnRango(String desdeIso, String hastaIso);
}
