package mx.itson.invernaderos.plataforma.reportes;

import mx.itson.invernaderos.common.domain.Invernadero;
import mx.itson.invernaderos.common.domain.Medicion;
import mx.itson.invernaderos.plataforma.persistencia.ISensorRepository;

import java.util.*;

/**
 * Módulo de Consultas y Reportes - Servicio de Reportes.
 * Prepara series temporales y resúmenes por invernadero para visualización gráfica y BI.
 */
public class ServicioReportes {
    private final ServicioConsultas servicioConsultas;
    private final ISensorRepository sensorRepository;

    public ServicioReportes(ServicioConsultas servicioConsultas, ISensorRepository sensorRepository) {
        this.servicioConsultas = servicioConsultas;
        this.sensorRepository = sensorRepository;
    }

    public Map<String, Object> generarReporteSeries(String sensorId, String desdeIso, String hastaIso) {
        List<Medicion> datos = (sensorId != null && !sensorId.isBlank())
                ? servicioConsultas.consultarPorSensor(sensorId, desdeIso, hastaIso)
                : servicioConsultas.consultarTodas(desdeIso, hastaIso);

        Map<String, Object> reporte = new LinkedHashMap<>();
        reporte.put("filtroSensor", sensorId != null ? sensorId : "TODOS");
        reporte.put("desde", desdeIso);
        reporte.put("hasta", hastaIso);
        reporte.put("cantidad", datos.size());
        reporte.put("series", datos);
        return reporte;
    }

    public List<Map<String, Object>> generarResumenInvernaderos(String desdeIso, String hastaIso) {
        List<Map<String, Object>> resumen = new ArrayList<>();
        for (Invernadero inv : sensorRepository.listarInvernaderos()) {
            resumen.add(servicioConsultas.calcularPromedioInvernadero(inv.getId(), desdeIso, hastaIso));
        }
        return resumen;
    }
}
