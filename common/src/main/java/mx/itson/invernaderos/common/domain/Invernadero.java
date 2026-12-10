package mx.itson.invernaderos.common.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * Entidad de dominio: Invernadero.
 */
public class Invernadero {
    private Long id;
    private String nombre;
    private String ubicacion;
    private List<Sensor> sensores = new ArrayList<>();

    public Invernadero() {
    }

    public Invernadero(Long id, String nombre, String ubicacion) {
        this.id = id;
        this.nombre = nombre;
        this.ubicacion = ubicacion;
    }

    public void agregarSensor(Sensor sensor) {
        if (sensor != null && !sensores.contains(sensor)) {
            sensores.add(sensor);
        }
    }

    public void removerSensor(Sensor sensor) {
        sensores.remove(sensor);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }

    public String getUbicacion() { return ubicacion; }
    public void setUbicacion(String ubicacion) { this.ubicacion = ubicacion; }

    public List<Sensor> getSensores() { return sensores; }
    public void setSensores(List<Sensor> sensores) { this.sensores = sensores; }
}
