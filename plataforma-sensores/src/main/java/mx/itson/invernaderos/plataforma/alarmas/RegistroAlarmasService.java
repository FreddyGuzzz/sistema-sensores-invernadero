package mx.itson.invernaderos.plataforma.alarmas;

import mx.itson.invernaderos.common.domain.Alarma;
import mx.itson.invernaderos.plataforma.persistencia.IAlarmaRepository;

import java.util.List;

/**
 * Módulo de Gestión de Alarmas - Registro e historial de alarmas disparadas.
 */
public class RegistroAlarmasService {
    private final IAlarmaRepository alarmaRepository;

    public RegistroAlarmasService(IAlarmaRepository alarmaRepository) {
        this.alarmaRepository = alarmaRepository;
    }

    public Alarma registrar(Alarma alarma) {
        return alarmaRepository.guardarAlarma(alarma);
    }

    public List<Alarma> listarRecientes(int limite) {
        return alarmaRepository.listarAlarmasRecientes(limite);
    }

    public boolean cerrarAlarma(Long alarmaId) {
        return alarmaRepository.cerrarAlarma(alarmaId);
    }
}
