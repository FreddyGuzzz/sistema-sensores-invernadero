package mx.itson.invernaderos.common.domain;

/**
 * Entidad de dominio: Notificación despachada a un canal (EMAIL o PUSH_MOVIL).
 */
public class Notificacion {
    private Long id;
    private Long alarmaId;
    private String fechaHora;
    private String canal; // EMAIL, PUSH_MOVIL
    private String destinatario;
    private String mensaje;
    private String estado; // PENDIENTE, ENTREGADA, FALLIDA

    public Notificacion() {
    }

    public Notificacion(Long alarmaId, String fechaHora, String canal, String destinatario, String mensaje) {
        this.alarmaId = alarmaId;
        this.fechaHora = fechaHora;
        this.canal = canal;
        this.destinatario = destinatario;
        this.mensaje = mensaje;
        this.estado = "PENDIENTE";
    }

    public void marcarEntregada() { this.estado = "ENTREGADA"; }
    public void marcarFallida() { this.estado = "FALLIDA"; }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getAlarmaId() { return alarmaId; }
    public void setAlarmaId(Long alarmaId) { this.alarmaId = alarmaId; }

    public String getFechaHora() { return fechaHora; }
    public void setFechaHora(String fechaHora) { this.fechaHora = fechaHora; }

    public String getCanal() { return canal; }
    public void setCanal(String canal) { this.canal = canal; }

    public String getDestinatario() { return destinatario; }
    public void setDestinatario(String destinatario) { this.destinatario = destinatario; }

    public String getMensaje() { return mensaje; }
    public void setMensaje(String mensaje) { this.mensaje = mensaje; }

    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }
}
