package mx.itson.invernaderos.common.domain;

/**
 * Entidad de dominio: Medición normalizada de temperatura (°C) y humedad (%).
 */
public class Medicion {
    private Long id;
    private String sensorId;
    private String fechaHora; // ISO-8601 UTC string
    private double temperatura;
    private double humedad;
    private String fabricanteOrigen;

    public Medicion() {
    }

    public Medicion(String sensorId, String fechaHora, double temperatura, double humedad, String fabricanteOrigen) {
        this.sensorId = sensorId;
        this.fechaHora = fechaHora;
        this.temperatura = temperatura;
        this.humedad = humedad;
        this.fabricanteOrigen = fabricanteOrigen;
    }

    public boolean esTemperaturaValida() {
        return temperatura >= -40.0 && temperatura <= 100.0;
    }

    public boolean esHumedadValida() {
        return humedad >= 0.0 && humedad <= 100.0;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getSensorId() { return sensorId; }
    public void setSensorId(String sensorId) { this.sensorId = sensorId; }

    public String getFechaHora() { return fechaHora; }
    public void setFechaHora(String fechaHora) { this.fechaHora = fechaHora; }

    public double getTemperatura() { return temperatura; }
    public void setTemperatura(double temperatura) { this.temperatura = temperatura; }

    public double getHumedad() { return humedad; }
    public void setHumedad(double humedad) { this.humedad = humedad; }

    public String getFabricanteOrigen() { return fabricanteOrigen; }
    public void setFabricanteOrigen(String fabricanteOrigen) { this.fabricanteOrigen = fabricanteOrigen; }

    @Override
    public String toString() {
        return String.format("Medicion{sensor='%s', temp=%.2f°C, hum=%.2f%%, fecha='%s', fabricante='%s'}",
                sensorId, temperatura, humedad, fechaHora, fabricanteOrigen);
    }
}
