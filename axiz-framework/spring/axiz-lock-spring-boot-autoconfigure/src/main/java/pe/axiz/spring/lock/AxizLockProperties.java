package pe.axiz.spring.lock;

import java.time.Duration;
import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Locks distribuidos ({@code axiz.lock.*}) para serializar el trabajo sobre un recurso (p. ej. una
 * cuenta).
 *
 * @param store {@code redis}, {@code dynamodb} o {@code memory} (instancia única, pruebas)
 * @param pollInterval espera entre intentos de adquisición
 * @param enabled activa la autoconfiguración de esta capacidad
 */
@ConfigurationProperties("axiz.lock")
public record AxizLockProperties(
    @DefaultValue("true") Boolean enabled,
    String store,
    @DefaultValue("100ms") Duration pollInterval) {
  public AxizLockProperties {
    enabled = Objects.requireNonNullElse(enabled, true);
    if (store == null || store.isBlank())
      throw new IllegalArgumentException(
          "axiz.lock.store is required (redis or dynamodb; memory only in local, test or ci)");
  }
}
