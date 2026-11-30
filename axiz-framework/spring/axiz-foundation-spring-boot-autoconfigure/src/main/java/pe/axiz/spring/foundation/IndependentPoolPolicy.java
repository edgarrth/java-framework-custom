package pe.axiz.spring.foundation;

import java.time.Duration;
import java.util.Objects;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Reserva física independiente de las conexiones de negocio.
 *
 * @param maxSize máximo de conexiones de la capacidad, entre 1 y 32
 * @param acquireTimeout tiempo máximo de adquisición, al menos 250 ms
 */
public record IndependentPoolPolicy(
    @DefaultValue("2") int maxSize, @DefaultValue("5s") Duration acquireTimeout) {
  public IndependentPoolPolicy {
    if (maxSize < 1 || maxSize > 32)
      throw new IllegalArgumentException("pool.max-size debe estar entre 1 y 32");
    Objects.requireNonNull(acquireTimeout, "pool.acquire-timeout es obligatorio");
    if (acquireTimeout.compareTo(Duration.ofMillis(250)) < 0)
      throw new IllegalArgumentException("pool.acquire-timeout debe ser al menos 250ms");
  }
}
