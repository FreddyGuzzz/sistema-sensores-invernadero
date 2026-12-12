package mx.itson.invernaderos.plataforma.reportes;

import mx.itson.invernaderos.common.domain.Invernadero;
import mx.itson.invernaderos.common.domain.Medicion;
import mx.itson.invernaderos.plataforma.persistencia.IMedicionRepository;
import mx.itson.invernaderos.plataforma.persistencia.ISensorRepository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Módulo de Consultas y Reportes - Servicio de Consultas.
 */
public class ServicioConsultas {
    private final IMedicionRepository medicionRepository;
    private final ISensorRepository sensorRepository;

    public ServicioConsultas(IMedicionRepository medicionRepository, ISensorRepository sensorRepository) {
        this.medicionRepository = medicionRepository;
        this.sensorRepository = sensorRepository;
    }

    public List<Medicion> consultarPorSensor(String sensorId, String desdeIso, String hastaIso) {
        return medicionRepository.buscarPorSensorYRango(sensorId, desdeIso, hastaIso);
    }

    public List<Medicion> consultarPorInvernadero(Long invernaderoId, String desdeIso, String hastaIso) {
        return medicionRepository.buscarPorInvernaderoYRango(invernaderoId, desdeIso, hastaIso);
    }

    public List<Medicion> consultarTodas(String desdeIso, String hastaIso) {
        return medicionRepository.buscarTodasEnRango(desdeIso, hastaIso);
    }

    public Map<String, Object> calcularPromedioInvernadero(Long invernaderoId, String desdeIso, String hastaIso) {
        List<Medicion> mediciones = medicionRepository.buscarPorInvernaderoYRango(invernaderoId, desdeIso, hastaIso);
        String nombre = sensorRepository.buscarInvernaderoPorId(invernaderoId)
                .map(Invernadero::getNombre)
                .orElse("Invernadero #" + invernaderoId);

        double avgTemp = mediciones.stream().mapToDouble(Medicion::getTemperatura).average().orElse(0.0);
        double avgHum = mediciones.stream().mapToDouble(Medicion::getHumedad).average().orElse(0.0);
        double maxTemp = mediciones.stream().mapToDouble(Medicion::getTemperatura).max().orElse(0.0);
        double minTemp = mediciones.stream().mapToDouble(Medicion::getTemperatura).min().orElse(0.0);

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("invernaderoId", invernaderoId);
        res.put("nombre", nombre);
        res.put("totalMediciones", mediciones.size());
        res.put("promedioTemperaturaC", Math.round(avgTemp * 100.0) / 100.0);
        res.put("promedioHumedadPct", Math.round(avgHum * 100.0) / 100.0);
        res.put("maxTemperaturaC", Math.round(maxTemp * 100.0) / 100.0);
        res.put("minTemperaturaC", Math.round(minTemp * 100.0) / 100.0);
        return res;
    }
}
