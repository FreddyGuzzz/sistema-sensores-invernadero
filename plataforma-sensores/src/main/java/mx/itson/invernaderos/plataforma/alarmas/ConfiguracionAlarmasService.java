package mx.itson.invernaderos.plataforma.alarmas;

import mx.itson.invernaderos.common.domain.ReglaAlarma;
import mx.itson.invernaderos.plataforma.persistencia.IAlarmaRepository;

import java.util.List;

/**
 * Módulo de Gestión de Alarmas - Configuración de reglas de umbral.
 */
public class ConfiguracionAlarmasService {
    private final IAlarmaRepository alarmaRepository;

    public ConfiguracionAlarmasService(IAlarmaRepository alarmaRepository) {
        this.alarmaRepository = alarmaRepository;
    }

    public ReglaAlarma crearRegla(ReglaAlarma regla) {
        if (regla.getSensorId() == null || regla.getSensorId().isBlank()) {
            throw new IllegalArgumentException("sensorId es obligatorio");
        }
        if (regla.getCorreoDestino() == null || regla.getCorreoDestino().isBlank()) {
            regla.setCorreoDestino("encargado@invernaderos-sonora.mx");
        }
        if (regla.getDispositivoMovil() == null || regla.getDispositivoMovil().isBlank()) {
            regla.setDispositivoMovil("device-token-invernadero-01");
        }
        return alarmaRepository.guardarRegla(regla);
    }

    public List<ReglaAlarma> listarReglas() {
        return alarmaRepository.listarReglas();
    }

    public boolean eliminarRegla(Long reglaId) {
        return alarmaRepository.eliminarRegla(reglaId);
    }
}
