package pe.axiz.spring.inbox.r2dbc;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuración de almacenamiento R2DBC para el inbox.
 *
 * @param statementTimeout límite de ejecución de sentencias de la capacidad
 */
@ConfigurationProperties("axiz.inbox")
public record AxizInboxR2dbcProperties(@DefaultValue("10s") Duration statementTimeout) {}
