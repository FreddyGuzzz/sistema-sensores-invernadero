package mx.itson.invernaderos.plataforma.persistencia;

import mx.itson.invernaderos.common.domain.Invernadero;
import mx.itson.invernaderos.common.domain.Sensor;

import java.util.List;
import java.util.Optional;

/**
 * Interfaz Repository para sensores e invernaderos.
 */
public interface ISensorRepository {
    Invernadero guardarInvernadero(Invernadero invernadero);
    List<Invernadero> listarInvernaderos();
    Optional<Invernadero> buscarInvernaderoPorId(Long id);

    void guardarSensor(Sensor sensor);
    Optional<Sensor> buscarPorId(String identificador);
    List<Sensor> listarTodos();
    List<Sensor> listarPorInvernadero(Long invernaderoId);
    boolean actualizarEstado(String identificador, String nuevoEstado);
}
