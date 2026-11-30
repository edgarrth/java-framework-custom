package pe.axiz.spring.messaging.properties;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Límite de llamadas a la API aplicado solo a los clientes de mensajería creados por Axiz, no a los
 * clientes de la aplicación.
 *
 * @param apiCallTimeout presupuesto de una llamada al SDK, incluidos sus reintentos
 */
@ConfigurationProperties("axiz.messaging.aws")
public record AxizMessagingAwsClientProperties(@DefaultValue("10s") Duration apiCallTimeout) {
  public AxizMessagingAwsClientProperties {
    if (apiCallTimeout.toNanos() <= 0)
      throw new IllegalArgumentException("axiz.messaging.aws.api-call-timeout debe ser positivo");
  }
}
