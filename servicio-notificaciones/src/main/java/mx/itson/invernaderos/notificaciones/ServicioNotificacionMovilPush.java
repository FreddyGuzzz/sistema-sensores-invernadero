package mx.itson.invernaderos.notificaciones;

import mx.itson.invernaderos.common.domain.Notificacion;
import mx.itson.invernaderos.common.events.EventoAlarmaActivada;
import mx.itson.invernaderos.common.messaging.JsonUtil;
import mx.itson.invernaderos.common.security.CryptoUtil;
import mx.itson.invernaderos.common.security.SecurityConfig;
import mx.itson.invernaderos.common.security.TlsContextFactory;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Canal SEGURO de Notificación Móvil Push:
 *  - Transporte cifrado HTTPS (TLS 1.3).
 *  - Autenticación con Bearer Token + Firma de integridad X-Signature-SHA256 (HMAC-SHA256).
 */
public class ServicioNotificacionMovilPush implements ICanalNotificacion {
    private final String pushEndpointUrl;
    private final String bearerToken;
    private final String hmacSecret;
    private final HttpClient httpClient;

    public ServicioNotificacionMovilPush(String pushEndpointUrl) throws Exception {
        this(pushEndpointUrl,
                SecurityConfig.resolveCertPath(SecurityConfig.TRUSTSTORE_PATH),
                SecurityConfig.requireStorePassword(),
                SecurityConfig.PUSH_BEARER_TOKEN,
                SecurityConfig.PUSH_HMAC_SECRET);
    }

    public ServicioNotificacionMovilPush(String pushEndpointUrl, Path truststorePath, String storePassword,
                                         String bearerToken, String hmacSecret) throws Exception {
        this.pushEndpointUrl = pushEndpointUrl;
        this.bearerToken = bearerToken;
        this.hmacSecret = hmacSecret;
        this.httpClient = TlsContextFactory.createHttpsClient(truststorePath, storePassword);
    }

    @Override
    public String getNombreCanal() {
        return "PUSH_MOVIL_HTTPS";
    }

    @Override
    public Notificacion enviar(EventoAlarmaActivada evento) {
        Notificacion notif = new Notificacion(
                evento.getAlarma().getId(),
                Instant.now().toString(),
                getNombreCanal(),
                evento.getDispositivoMovil(),
                evento.getMensajeResumen()
        );

        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("deviceToken", evento.getDispositivoMovil());
            payload.put("title", "Alerta de Invernadero: " + evento.getNombreInvernadero());
            payload.put("body", evento.getMensajeResumen());
            payload.put("priority", "HIGH");
            payload.put("sensorId", evento.getAlarma().getSensorId());
            payload.put("timestamp", evento.getAlarma().getFechaHora());

            String jsonBody = JsonUtil.toJson(payload);
            String signature = CryptoUtil.hmacSha256Hex(jsonBody, hmacSecret);

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(pushEndpointUrl))
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .header("Authorization", "Bearer " + bearerToken)
                    .header("X-Signature-SHA256", signature)
                    .timeout(Duration.ofSeconds(5))
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                    .build();

            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                notif.marcarEntregada();
                System.out.printf("[NOTIF-PUSH][HTTPS+Bearer+HMAC] Push ENTREGADO a '%s' (HTTP %d)%n",
                        evento.getDispositivoMovil(), resp.statusCode());
            } else {
                notif.marcarFallida();
                System.err.printf("[NOTIF-PUSH][ERROR] Pasarela Push respondió HTTP %d (%s)%n",
                        resp.statusCode(), resp.body());
            }
        } catch (Exception e) {
            notif.marcarFallida();
            System.err.printf("[NOTIF-PUSH][ERROR] Fallo enviando Push HTTPS a %s -> %s%n",
                    pushEndpointUrl, e.getMessage());
        }
        return notif;
    }
}
