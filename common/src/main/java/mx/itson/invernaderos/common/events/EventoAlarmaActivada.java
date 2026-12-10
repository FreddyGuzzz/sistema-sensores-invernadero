package mx.itson.invernaderos.common.events;

import mx.itson.invernaderos.common.domain.Alarma;

/**
 * Evento de dominio publicado por el Motor de Reglas cuando una medición supera un umbral.
 */
public class EventoAlarmaActivada {
    private Alarma alarma;
    private String nombreInvernadero;
    private String correoDestino;
    private String dispositivoMovil;
    private String mensajeResumen;

    public EventoAlarmaActivada() {
    }

    public EventoAlarmaActivada(Alarma alarma, String nombreInvernadero, String correoDestino,
                                String dispositivoMovil, String mensajeResumen) {
        this.alarma = alarma;
        this.nombreInvernadero = nombreInvernadero;
        this.correoDestino = correoDestino;
        this.dispositivoMovil = dispositivoMovil;
        this.mensajeResumen = mensajeResumen;
    }

    public Alarma getAlarma() { return alarma; }
    public void setAlarma(Alarma alarma) { this.alarma = alarma; }

    public String getNombreInvernadero() { return nombreInvernadero; }
    public void setNombreInvernadero(String nombreInvernadero) { this.nombreInvernadero = nombreInvernadero; }

    public String getCorreoDestino() { return correoDestino; }
    public void setCorreoDestino(String correoDestino) { this.correoDestino = correoDestino; }

    public String getDispositivoMovil() { return dispositivoMovil; }
    public void setDispositivoMovil(String dispositivoMovil) { this.dispositivoMovil = dispositivoMovil; }

    public String getMensajeResumen() { return mensajeResumen; }
    public void setMensajeResumen(String mensajeResumen) { this.mensajeResumen = mensajeResumen; }
}
