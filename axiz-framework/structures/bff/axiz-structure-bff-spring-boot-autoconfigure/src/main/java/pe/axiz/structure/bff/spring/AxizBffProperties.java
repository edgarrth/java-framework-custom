package pe.axiz.structure.bff.spring;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Presupuesto de composición de respuestas del BFF.
 *
 * @param timeout tiempo máximo de composición, positivo
 */
@ConfigurationProperties("axiz.bff")
public record AxizBffProperties(@DefaultValue("3s") Duration timeout) {
  public AxizBffProperties {
    if (!timeout.isPositive())
      throw new IllegalArgumentException("axiz.bff.timeout debe ser positivo");
  }
}
