package pe.axiz.spring.notification;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuración de las notificaciones publicadas como eventos.
 *
 * @param enabled activa la capacidad de notificaciones
 * @param destination nombre lógico del destino de eventos de notificación
 */
@ConfigurationProperties("axiz.notification")
public record AxizNotificationProperties(
    @DefaultValue("true") boolean enabled, @DefaultValue("notifications") String destination) {}
