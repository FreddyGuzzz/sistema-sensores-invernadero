package mx.itson.invernaderos.plataforma.sensores;

import mx.itson.invernaderos.common.domain.Invernadero;
import mx.itson.invernaderos.common.domain.Sensor;
import mx.itson.invernaderos.plataforma.persistencia.ISensorRepository;

import java.util.List;
import java.util.Optional;

/**
 * Módulo de Gestión de Sensores.
 * Operaciones administrativas CRUD directas (sin pasar por el bus de eventos).
 */
public class RegistroSensoresService {
    private final ISensorRepository sensorRepository;

    public RegistroSensoresService(ISensorRepository sensorRepository) {
        this.sensorRepository = sensorRepository;
    }

    public Invernadero registrarInvernadero(String nombre, String ubicacion) {
        return sensorRepository.guardarInvernadero(new Invernadero(null, nombre, ubicacion));
    }

    public List<Invernadero> listarInvernaderos() {
        return sensorRepository.listarInvernaderos();
    }

    public Sensor registrarSensor(Sensor sensor) {
        if (sensor.getIdentificador() == null || sensor.getIdentificador().isBlank()) {
            throw new IllegalArgumentException("El identificador del sensor es obligatorio");
        }
        if (sensor.getEstado() == null || sensor.getEstado().isBlank()) {
            sensor.activar();
        }
        sensorRepository.guardarSensor(sensor);
        return sensor;
    }

    public List<Sensor> listarSensores() {
        return sensorRepository.listarTodos();
    }

    public Optional<Sensor> buscarSensor(String identificador) {
        return sensorRepository.buscarPorId(identificador);
    }

    public boolean cambiarEstado(String identificador, String estado) {
        return sensorRepository.actualizarEstado(identificador, estado);
    }
}
