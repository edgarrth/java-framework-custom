package pe.axiz.spring.secrets;

import java.time.Duration;
import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Política de caché compartida; la selección de fuentes corresponde a las integraciones.
 *
 * @param enabled activa la autoconfiguración de esta capacidad
 * @param cacheTtl tiempo de conservación en caché de los secretos resueltos
 */
@ConfigurationProperties("axiz.secrets")
public record AxizSecretsProperties(
    @DefaultValue("true") Boolean enabled, @DefaultValue("5m") Duration cacheTtl) {
  public AxizSecretsProperties {
    enabled = Objects.requireNonNullElse(enabled, true);
    if (!cacheTtl.isPositive())
      throw new IllegalArgumentException("axiz.secrets.cache-ttl must be positive");
  }
}
