package mx.itson.invernaderos.notificaciones;

import mx.itson.invernaderos.common.events.EventoAlarmaActivada;
import mx.itson.invernaderos.common.events.Topicos;
import mx.itson.invernaderos.common.messaging.BrokerTcpClient;
import mx.itson.invernaderos.common.messaging.JsonUtil;
import mx.itson.invernaderos.common.security.SecurityConfig;

import java.util.List;

/**
 * Punto de entrada del Nodo SEGURO Servicio de Notificaciones.
 * Se conecta vía TLS 1.3 al Broker MOM usando TOKEN_NOTIFICACIONES (ACL: solo SUBSCRIBE alarma.activada)
 * y despacha alertas mediante SMTPS + AUTH PLAIN y HTTPS Push + Bearer + HMAC-SHA256.
 */
public class NotificacionesMain {
    public static void main(String[] args) throws Exception {
        String brokerHost = args.length > 0 ? args[0] : "localhost";
        int brokerPort = args.length > 1 ? Integer.parseInt(args[1]) : 6000;
        String smtpHost = args.length > 2 ? args[2] : "localhost";
        int smtpPort = args.length > 3 ? Integer.parseInt(args[3]) : 2525;
        String pushUrl = args.length > 4 ? args[4] : "https://localhost:9443/push/send";

        List<ICanalNotificacion> canales = List.of(
                new ServicioCorreoSmtp(smtpHost, smtpPort),
                new ServicioNotificacionMovilPush(pushUrl)
        );

        BrokerTcpClient brokerClient = new BrokerTcpClient(brokerHost, brokerPort, SecurityConfig.TOKEN_NOTIFICACIONES);
        brokerClient.suscribir(Topicos.ALARMA_ACTIVADA, "servicio-notificaciones", envelope -> {
            EventoAlarmaActivada ev = JsonUtil.fromJson(envelope.getPayloadJson(), EventoAlarmaActivada.class);
            if (ev != null) {
                System.out.println("--------------------------------------------------------------------");
                System.out.println("[NOTIFICACIONES] Evento AlarmaActivada verificado (TLS+HMAC):");
                System.out.println("  >> " + ev.getMensajeResumen());
                for (ICanalNotificacion canal : canales) {
                    canal.enviar(ev);
                }
                System.out.println("--------------------------------------------------------------------");
            }
        });

        System.out.println("====================================================================");
        System.out.println(" [SERVICIO SEGURO DE NOTIFICACIONES] Activo");
        System.out.printf("  - Broker MOM (TLS 1.3) : %s:%d (ACL: %s)%n", brokerHost, brokerPort, Topicos.ALARMA_ACTIVADA);
        System.out.printf("  - Canal Correo         : SMTPS %s:%d (TLS 1.3 + AUTH PLAIN)%n", smtpHost, smtpPort);
        System.out.printf("  - Canal Móvil          : HTTPS %s (Bearer + HMAC)%n", pushUrl);
        System.out.println("====================================================================");

        Runtime.getRuntime().addShutdownHook(new Thread(brokerClient::close));
        Thread.currentThread().join();
    }
}
