package pe.axiz.spring.config.properties;

import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Contrato único de la configuración transversal, independiente de su mecanismo de carga.
 *
 * @param environment entorno lógico; ausente se trata como productivo por los controles de
 *     seguridad
 * @param required nombres de las propiedades que el servicio exige al arrancar
 * @param enabled activa la autoconfiguración de esta capacidad
 */
@ConfigurationProperties("axiz.config")
public record AxizConfigProperties(
    @DefaultValue("true") Boolean enabled,
    @Nullable String environment,
    @DefaultValue List<String> required) {
  public AxizConfigProperties {
    enabled = Objects.requireNonNullElse(enabled, true);
    required = List.copyOf(required);
  }
}
