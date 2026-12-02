package pe.axiz.spring.saga;

import java.time.Duration;
import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Sagas orquestadas ({@code axiz.saga.*}) con estado persistido y compensación.
 *
 * @param stepAttempts intentos de un paso ante fallos transitorios
 * @param compensationAttempts intentos de una compensación
 * @param initialDelay retraso del primer reintento
 * @param maxDelay tope del retraso de reintento
 * @param enabled activa la autoconfiguración de esta capacidad
 * @param executionLease plazo de posesión de una ejecución de saga por una réplica
 */
@ConfigurationProperties("axiz.saga")
public record AxizSagaProperties(
    @DefaultValue("true") Boolean enabled,
    @DefaultValue("3") int stepAttempts,
    @DefaultValue("5") int compensationAttempts,
    @DefaultValue("200ms") Duration initialDelay,
    @DefaultValue("5s") Duration maxDelay,
    @DefaultValue("30s") Duration executionLease) {
  public AxizSagaProperties {
    enabled = Objects.requireNonNullElse(enabled, true);
  }
}
