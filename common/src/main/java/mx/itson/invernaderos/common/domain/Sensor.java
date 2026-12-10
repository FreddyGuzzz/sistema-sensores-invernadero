package mx.itson.invernaderos.common.domain;

/**
 * Entidad de dominio: Sensor físico instalado en un invernadero.
 */
public class Sensor {
    private String identificador;
    private Long invernaderoId;
    private String marca;
    private String modelo;
    private String estado; // ACTIVO, INACTIVO
    private String informacionInterpretacion; // Ej: "AGROSENSE_V1", "ESP32_COMPACT", "GREENTECH_FAHRENHEIT"

    public Sensor() {
    }

    public Sensor(String identificador, Long invernaderoId, String marca, String modelo,
                  String estado, String informacionInterpretacion) {
        this.identificador = identificador;
        this.invernaderoId = invernaderoId;
        this.marca = marca;
        this.modelo = modelo;
        this.estado = estado;
        this.informacionInterpretacion = informacionInterpretacion;
    }

    public void activar() { this.estado = "ACTIVO"; }
    public void desactivar() { this.estado = "INACTIVO"; }
    public boolean estaActivo() { return "ACTIVO".equalsIgnoreCase(this.estado); }

    public String getIdentificador() { return identificador; }
    public void setIdentificador(String identificador) { this.identificador = identificador; }

    public Long getInvernaderoId() { return invernaderoId; }
    public void setInvernaderoId(Long invernaderoId) { this.invernaderoId = invernaderoId; }

    public String getMarca() { return marca; }
    public void setMarca(String marca) { this.marca = marca; }

    public String getModelo() { return modelo; }
    public void setModelo(String modelo) { this.modelo = modelo; }

    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }

    public String getInformacionInterpretacion() { return informacionInterpretacion; }
    public void setInformacionInterpretacion(String informacionInterpretacion) {
        this.informacionInterpretacion = informacionInterpretacion;
    }
}
