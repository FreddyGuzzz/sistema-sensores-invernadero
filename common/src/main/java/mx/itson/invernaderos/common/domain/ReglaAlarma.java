package mx.itson.invernaderos.common.domain;

/**
 * Entidad de dominio: Regla configurable de alarma sobre temperatura o humedad.
 */
public class ReglaAlarma {
    private Long id;
    private String sensorId;
    private String tipo; // TEMPERATURA_MAX, TEMPERATURA_MIN, HUMEDAD_MAX, HUMEDAD_MIN
    private double valorUmbral;
    private boolean activa;
    private String correoDestino;
    private String dispositivoMovil;

    public ReglaAlarma() {
    }

    public ReglaAlarma(Long id, String sensorId, String tipo, double valorUmbral,
                       boolean activa, String correoDestino, String dispositivoMovil) {
        this.id = id;
        this.sensorId = sensorId;
        this.tipo = tipo;
        this.valorUmbral = valorUmbral;
        this.activa = activa;
        this.correoDestino = correoDestino;
        this.dispositivoMovil = dispositivoMovil;
    }

    public boolean evaluar(Medicion medicion) {
        if (!activa || medicion == null) return false;
        return switch (tipo.toUpperCase()) {
            case "TEMPERATURA_MAX" -> medicion.getTemperatura() > valorUmbral;
            case "TEMPERATURA_MIN" -> medicion.getTemperatura() < valorUmbral;
            case "HUMEDAD_MAX" -> medicion.getHumedad() > valorUmbral;
            case "HUMEDAD_MIN" -> medicion.getHumedad() < valorUmbral;
            default -> false;
        };
    }

    public double extraerValorEvaluado(Medicion medicion) {
        return tipo.toUpperCase().startsWith("TEMPERATURA")
                ? medicion.getTemperatura()
                : medicion.getHumedad();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getSensorId() { return sensorId; }
    public void setSensorId(String sensorId) { this.sensorId = sensorId; }

    public String getTipo() { return tipo; }
    public void setTipo(String tipo) { this.tipo = tipo; }

    public double getValorUmbral() { return valorUmbral; }
    public void setValorUmbral(double valorUmbral) { this.valorUmbral = valorUmbral; }

    public boolean isActiva() { return activa; }
    public void setActiva(boolean activa) { this.activa = activa; }

    public String getCorreoDestino() { return correoDestino; }
    public void setCorreoDestino(String correoDestino) { this.correoDestino = correoDestino; }

    public String getDispositivoMovil() { return dispositivoMovil; }
    public void setDispositivoMovil(String dispositivoMovil) { this.dispositivoMovil = dispositivoMovil; }
}
