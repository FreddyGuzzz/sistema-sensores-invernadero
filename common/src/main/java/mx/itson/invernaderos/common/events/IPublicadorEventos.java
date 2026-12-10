package mx.itson.invernaderos.common.events;

/**
 * Interfaz provista por el Módulo de Comunicación para publicar eventos.
 */
public interface IPublicadorEventos {
    void publicar(String topico, String origen, Object payload);
}
