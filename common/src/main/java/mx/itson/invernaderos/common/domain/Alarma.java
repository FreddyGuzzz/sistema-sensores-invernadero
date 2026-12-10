package mx.itson.invernaderos.common.domain;

/**
 * Entidad de dominio: Alarma generada cuando una medición viola una regla configurada.
 */
public class Alarma {
    private Long id;
    private String sensorId;
    private Long reglaId;
    private String tipoRegla;
    private String fechaHora;
    private double valorQueProvocoAlarma;
    private double valorUmbral;
    private String estado; // ACTIVA, CERRADA

    public Alarma() {
    }

    public Alarma(String sensorId, Long reglaId, String tipoRegla, String fechaHora,
                  double valorQueProvocoAlarma, double valorUmbral, String estado) {
        this.sensorId = sensorId;
        this.reglaId = reglaId;
        this.tipoRegla = tipoRegla;
        this.fechaHora = fechaHora;
        this.valorQueProvocoAlarma = valorQueProvocoAlarma;
        this.valorUmbral = valorUmbral;
        this.estado = estado;
    }

    public void activar() { this.estado = "ACTIVA"; }
    public void cerrar() { this.estado = "CERRADA"; }
    public boolean estaActiva() { return "ACTIVA".equalsIgnoreCase(this.estado); }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getSensorId() { return sensorId; }
    public void setSensorId(String sensorId) { this.sensorId = sensorId; }

    public Long getReglaId() { return reglaId; }
    public void setReglaId(Long reglaId) { this.reglaId = reglaId; }

    public String getTipoRegla() { return tipoRegla; }
    public void setTipoRegla(String tipoRegla) { this.tipoRegla = tipoRegla; }

    public String getFechaHora() { return fechaHora; }
    public void setFechaHora(String fechaHora) { this.fechaHora = fechaHora; }

    public double getValorQueProvocoAlarma() { return valorQueProvocoAlarma; }
    public void setValorQueProvocoAlarma(double valorQueProvocoAlarma) { this.valorQueProvocoAlarma = valorQueProvocoAlarma; }

    public double getValorUmbral() { return valorUmbral; }
    public void setValorUmbral(double valorUmbral) { this.valorUmbral = valorUmbral; }

    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }
}
