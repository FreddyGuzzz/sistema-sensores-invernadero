package mx.itson.invernaderos.notificaciones;

import mx.itson.invernaderos.common.domain.Notificacion;
import mx.itson.invernaderos.common.events.EventoAlarmaActivada;
import mx.itson.invernaderos.common.security.SecurityConfig;
import mx.itson.invernaderos.common.security.TlsContextFactory;

import javax.net.ssl.SSLSocket;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Base64;

/**
 * Canal SEGURO de Notificación por Correo Electrónico:
 *  - Transporte cifrado SMTPS (SMTP sobre TLS 1.3).
 *  - Autenticación SMTP AUTH PLAIN (RFC 4616) antes de aceptar MAIL FROM / DATA.
 */
public class ServicioCorreoSmtp implements ICanalNotificacion {
    private final String smtpHost;
    private final int smtpPort;
    private final Path truststorePath;
    private final String storePassword;
    private final String smtpUser;
    private final String smtpPass;

    public ServicioCorreoSmtp(String smtpHost, int smtpPort) {
        this(smtpHost, smtpPort,
                SecurityConfig.resolveCertPath(SecurityConfig.TRUSTSTORE_PATH),
                SecurityConfig.requireStorePassword(),
                SecurityConfig.SMTP_USER,
                SecurityConfig.SMTP_PASS);
    }

    public ServicioCorreoSmtp(String smtpHost, int smtpPort, Path truststorePath, String storePassword,
                              String smtpUser, String smtpPass) {
        this.smtpHost = smtpHost;
        this.smtpPort = smtpPort;
        this.truststorePath = truststorePath;
        this.storePassword = storePassword;
        this.smtpUser = smtpUser;
        this.smtpPass = smtpPass;
    }

    @Override
    public String getNombreCanal() {
        return "EMAIL_SMTPS";
    }

    @Override
    public Notificacion enviar(EventoAlarmaActivada evento) {
        Notificacion notif = new Notificacion(
                evento.getAlarma().getId(),
                Instant.now().toString(),
                getNombreCanal(),
                evento.getCorreoDestino(),
                evento.getMensajeResumen()
        );

        try (SSLSocket socket = TlsContextFactory.createClientSocket(smtpHost, smtpPort, truststorePath, storePassword);
             BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
             BufferedWriter out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))) {

            socket.setSoTimeout(5000);
            leerRespuesta(in, "220");
            enviarComando(out, in, "EHLO plataforma-invernaderos.itson.mx", "250");

            // SMTP AUTH PLAIN sobre canal cifrado TLS 1.3
            String plainToken = Base64.getEncoder().encodeToString(
                    ("\0" + smtpUser + "\0" + smtpPass).getBytes(StandardCharsets.UTF_8));
            enviarComando(out, in, "AUTH PLAIN " + plainToken, "235");

            enviarComando(out, in, "MAIL FROM:<" + smtpUser + ">", "250");
            enviarComando(out, in, "RCPT TO:<" + evento.getCorreoDestino() + ">", "250");
            enviarComando(out, in, "DATA", "354");

            out.write("From: Alertas Invernadero <" + smtpUser + ">\r\n");
            out.write("To: " + evento.getCorreoDestino() + "\r\n");
            out.write("Subject: [ALARMA] " + evento.getAlarma().getTipoRegla() + " - " + evento.getNombreInvernadero() + "\r\n");
            out.write("Content-Type: text/plain; charset=UTF-8\r\n\r\n");
            out.write(evento.getMensajeResumen() + "\r\n");
            out.write("Fecha/Hora: " + evento.getAlarma().getFechaHora() + "\r\n");
            out.write(".\r\n");
            out.flush();
            leerRespuesta(in, "250");

            enviarComando(out, in, "QUIT", "221");
            notif.marcarEntregada();
            System.out.printf("[NOTIF-EMAIL][SMTPS %s + AUTH] Correo ENTREGADO a %s vía %s:%d%n",
                    socket.getSession().getProtocol(), evento.getCorreoDestino(), smtpHost, smtpPort);
        } catch (Exception e) {
            notif.marcarFallida();
            System.err.printf("[NOTIF-EMAIL][ERROR] Fallo SMTPS hacia %s:%d -> %s%n",
                    smtpHost, smtpPort, e.getMessage());
        }
        return notif;
    }

    private void enviarComando(BufferedWriter out, BufferedReader in, String cmd, String codigoEsperado) throws IOException {
        out.write(cmd + "\r\n");
        out.flush();
        leerRespuesta(in, codigoEsperado);
    }

    private void leerRespuesta(BufferedReader in, String codigoEsperado) throws IOException {
        String resp = in.readLine();
        if (resp == null || !resp.startsWith(codigoEsperado)) {
            throw new IOException("Respuesta SMTPS inesperada (esperado " + codigoEsperado + "): " + resp);
        }
    }
}
