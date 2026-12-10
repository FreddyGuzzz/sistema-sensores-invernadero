package mx.itson.invernaderos.common.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Envoltorio seguro de mensajes enviados a través del Broker MOM (TLS 1.3 + Auth Token + HMAC-SHA256).
 */
public class EventoEnvelope {
    private String accion; // PUBLISH, SUBSCRIBE, EVENT, PUB_ACK, SUB_ACK, AUTH_ERROR, PING, PONG
    private String eventoId;
    private String topico;
    private String clienteId;
    private String origen;
    private String timestamp;
    private String payloadJson;
    private String authToken;
    private String hmacFirma;
    private Integer suscriptoresNotificados;
    private String estado;
    private String detalleError;

    public EventoEnvelope() {
    }

    public static EventoEnvelope crearPublicacion(String topico, String origen, String payloadJson,
                                                  String authToken, String hmacFirma) {
        EventoEnvelope env = new EventoEnvelope();
        env.accion = "PUBLISH";
        env.eventoId = UUID.randomUUID().toString();
        env.topico = topico;
        env.origen = origen;
        env.timestamp = Instant.now().toString();
        env.payloadJson = payloadJson;
        env.authToken = authToken;
        env.hmacFirma = hmacFirma;
        return env;
    }

    public static EventoEnvelope crearSuscripcion(String topico, String clienteId, String authToken) {
        EventoEnvelope env = new EventoEnvelope();
        env.accion = "SUBSCRIBE";
        env.topico = topico;
        env.clienteId = clienteId;
        env.authToken = authToken;
        env.timestamp = Instant.now().toString();
        return env;
    }

    public String getAccion() { return accion; }
    public void setAccion(String accion) { this.accion = accion; }

    public String getEventoId() { return eventoId; }
    public void setEventoId(String eventoId) { this.eventoId = eventoId; }

    public String getTopico() { return topico; }
    public void setTopico(String topico) { this.topico = topico; }

    public String getClienteId() { return clienteId; }
    public void setClienteId(String clienteId) { this.clienteId = clienteId; }

    public String getOrigen() { return origen; }
    public void setOrigen(String origen) { this.origen = origen; }

    public String getTimestamp() { return timestamp; }
    public void setTimestamp(String timestamp) { this.timestamp = timestamp; }

    public String getPayloadJson() { return payloadJson; }
    public void setPayloadJson(String payloadJson) { this.payloadJson = payloadJson; }

    public String getAuthToken() { return authToken; }
    public void setAuthToken(String authToken) { this.authToken = authToken; }

    public String getHmacFirma() { return hmacFirma; }
    public void setHmacFirma(String hmacFirma) { this.hmacFirma = hmacFirma; }

    public Integer getSuscriptoresNotificados() { return suscriptoresNotificados; }
    public void setSuscriptoresNotificados(Integer suscriptoresNotificados) {
        this.suscriptoresNotificados = suscriptoresNotificados;
    }

    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }

    public String getDetalleError() { return detalleError; }
    public void setDetalleError(String detalleError) { this.detalleError = detalleError; }
}
