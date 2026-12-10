package mx.itson.invernaderos.common.events;

import java.util.function.Consumer;

/**
 * Interfaz provista por el Módulo de Comunicación para suscribirse a eventos.
 */
public interface ISuscriptorEventos {
    void suscribir(String topico, String clienteId, Consumer<EventoEnvelope> manejador);
}
