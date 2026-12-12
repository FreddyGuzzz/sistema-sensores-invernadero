package mx.itson.invernaderos.plataforma.persistencia;

import mx.itson.invernaderos.common.domain.Medicion;
import mx.itson.invernaderos.common.events.EventoMedicionRecibida;
import mx.itson.invernaderos.common.events.ISuscriptorEventos;
import mx.itson.invernaderos.common.events.Topicos;
import mx.itson.invernaderos.common.messaging.JsonUtil;

/**
 * Suscriptor del Módulo de Persistencia al Bus de Eventos (tópico medicion.recibida).
 * Desacopla la escritura en base de datos de la recepción TCP de alta frecuencia.
 */
public class PersistenciaMedicionesSuscriptor {
    private final IMedicionRepository medicionRepository;

    public PersistenciaMedicionesSuscriptor(IMedicionRepository medicionRepository) {
        this.medicionRepository = medicionRepository;
    }

    public void iniciar(ISuscriptorEventos suscriptor) {
        suscriptor.suscribir(Topicos.MEDICION_RECIBIDA, "modulo-persistencia", envelope -> {
            EventoMedicionRecibida evento = JsonUtil.fromJson(envelope.getPayloadJson(), EventoMedicionRecibida.class);
            if (evento != null && evento.getMedicion() != null) {
                Medicion guardada = medicionRepository.guardar(evento.getMedicion());
                System.out.printf("[PERSISTENCIA] Medición #%d almacenada en SQLite: %s%n",
                        guardada.getId(), guardada);
            }
        });
    }
}
