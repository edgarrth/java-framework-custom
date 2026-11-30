package pe.axiz.spring.outbox.r2dbc;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuración del esquema y de las sentencias R2DBC.
 *
 * @param statementTimeout límite de ejecución de sentencias de la capacidad
 */
@ConfigurationProperties("axiz.outbox")
public record AxizOutboxR2dbcProperties(@DefaultValue("30s") Duration statementTimeout) {
  public AxizOutboxR2dbcProperties {
    if (statementTimeout.isNegative() || statementTimeout.isZero())
      throw new IllegalArgumentException("axiz.outbox.statement-timeout debe ser positivo");
  }
}
