package mx.itson.invernaderos.notificaciones;

import mx.itson.invernaderos.common.domain.Notificacion;
import mx.itson.invernaderos.common.events.EventoAlarmaActivada;

/**
 * Abstracción de canal de notificación (permite agregar nuevos canales como SMS/WhatsApp
 * sin modificar el Motor de Reglas ni el núcleo del despachador).
 */
public interface ICanalNotificacion {
    String getNombreCanal();
    Notificacion enviar(EventoAlarmaActivada evento);
}
