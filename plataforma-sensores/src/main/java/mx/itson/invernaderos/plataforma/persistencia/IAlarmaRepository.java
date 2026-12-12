package mx.itson.invernaderos.plataforma.persistencia;

import mx.itson.invernaderos.common.domain.Alarma;
import mx.itson.invernaderos.common.domain.ReglaAlarma;

import java.util.List;

/**
 * Interfaz Repository para reglas de alarma e historial de alarmas.
 */
public interface IAlarmaRepository {
    ReglaAlarma guardarRegla(ReglaAlarma regla);
    List<ReglaAlarma> listarReglas();
    List<ReglaAlarma> buscarReglasActivasPorSensor(String sensorId);
    boolean eliminarRegla(Long reglaId);

    Alarma guardarAlarma(Alarma alarma);
    List<Alarma> listarAlarmasRecientes(int limite);
    boolean cerrarAlarma(Long alarmaId);
}
