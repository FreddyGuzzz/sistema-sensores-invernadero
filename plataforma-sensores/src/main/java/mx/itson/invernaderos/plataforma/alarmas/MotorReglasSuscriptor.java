package mx.itson.invernaderos.plataforma.alarmas;

import mx.itson.invernaderos.common.domain.Alarma;
import mx.itson.invernaderos.common.domain.Invernadero;
import mx.itson.invernaderos.common.domain.Medicion;
import mx.itson.invernaderos.common.domain.ReglaAlarma;
import mx.itson.invernaderos.common.domain.Sensor;
import mx.itson.invernaderos.common.events.*;
import mx.itson.invernaderos.common.messaging.JsonUtil;
import mx.itson.invernaderos.plataforma.persistencia.IAlarmaRepository;
import mx.itson.invernaderos.plataforma.persistencia.ISensorRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Módulo de Gestión de Alarmas - Motor de Reglas.
 * Suscrito a 'medicion.recibida' en el Broker MOM; evalúa umbrales y publica 'alarma.activada'.
 */
public class MotorReglasSuscriptor {
    private final IAlarmaRepository alarmaRepository;
    private final ISensorRepository sensorRepository;
    private final IPublicadorEventos publicador;

    public MotorReglasSuscriptor(IAlarmaRepository alarmaRepository,
                                 ISensorRepository sensorRepository,
                                 IPublicadorEventos publicador) {
        this.alarmaRepository = alarmaRepository;
        this.sensorRepository = sensorRepository;
        this.publicador = publicador;
    }

    public void iniciar(ISuscriptorEventos suscriptor) {
        suscriptor.suscribir(Topicos.MEDICION_RECIBIDA, "modulo-motor-reglas", envelope -> {
            EventoMedicionRecibida ev = JsonUtil.fromJson(envelope.getPayloadJson(), EventoMedicionRecibida.class);
            if (ev != null && ev.getMedicion() != null) {
                evaluarMedicion(ev.getMedicion());
            }
        });
    }

    public void evaluarMedicion(Medicion medicion) {
        List<ReglaAlarma> reglas = alarmaRepository.buscarReglasActivasPorSensor(medicion.getSensorId());
        for (ReglaAlarma regla : reglas) {
            if (regla.evaluar(medicion)) {
                double valor = regla.extraerValorEvaluado(medicion);
                Alarma alarma = new Alarma(
                        medicion.getSensorId(),
                        regla.getId(),
                        regla.getTipo(),
                        Instant.now().toString(),
                        valor,
                        regla.getValorUmbral(),
                        "ACTIVA"
                );
                alarmaRepository.guardarAlarma(alarma);

                String nombreInv = resolverNombreInvernadero(medicion.getSensorId());
                String unidad = regla.getTipo().startsWith("TEMPERATURA") ? "°C" : "%";
                String resumen = String.format(
                        "ALERTA [%s] en %s (Sensor %s): valor %.2f%s violó umbral %.2f%s",
                        regla.getTipo(), nombreInv, medicion.getSensorId(), valor, unidad, regla.getValorUmbral(), unidad);

                System.out.println("[MOTOR-REGLAS] !!! " + resumen);

                EventoAlarmaActivada eventoAlarma = new EventoAlarmaActivada(
                        alarma,
                        nombreInv,
                        regla.getCorreoDestino(),
                        regla.getDispositivoMovil(),
                        resumen
                );
                publicador.publicar(Topicos.ALARMA_ACTIVADA, "modulo-motor-reglas", eventoAlarma);
            }
        }
    }

    private String resolverNombreInvernadero(String sensorId) {
        Optional<Sensor> sensor = sensorRepository.buscarPorId(sensorId);
        if (sensor.isPresent() && sensor.get().getInvernaderoId() != null) {
            return sensorRepository.buscarInvernaderoPorId(sensor.get().getInvernaderoId())
                    .map(Invernadero::getNombre)
                    .orElse("Invernadero #" + sensor.get().getInvernaderoId());
        }
        return "Invernadero Sin Asignar";
    }
}
