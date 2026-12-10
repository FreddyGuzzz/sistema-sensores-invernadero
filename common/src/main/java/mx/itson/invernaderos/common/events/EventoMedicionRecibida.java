package mx.itson.invernaderos.common.events;

import mx.itson.invernaderos.common.domain.Medicion;

/**
 * Evento de dominio publicado cuando el Módulo de Ingesta normaliza una trama binaria.
 */
public class EventoMedicionRecibida {
    private Medicion medicion;
    private String tramaHexOriginal;

    public EventoMedicionRecibida() {
    }

    public EventoMedicionRecibida(Medicion medicion, String tramaHexOriginal) {
        this.medicion = medicion;
        this.tramaHexOriginal = tramaHexOriginal;
    }

    public Medicion getMedicion() { return medicion; }
    public void setMedicion(Medicion medicion) { this.medicion = medicion; }

    public String getTramaHexOriginal() { return tramaHexOriginal; }
    public void setTramaHexOriginal(String tramaHexOriginal) { this.tramaHexOriginal = tramaHexOriginal; }
}
