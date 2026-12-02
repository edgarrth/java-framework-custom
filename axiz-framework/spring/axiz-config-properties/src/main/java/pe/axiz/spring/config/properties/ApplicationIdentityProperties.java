package pe.axiz.spring.config.properties;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Identidad externa de Spring compartida por las integraciones, sin activar ninguna capacidad.
 *
 * @param name nombre de aplicación; la ausencia conserva el default específico de cada consumidor
 */
@ConfigurationProperties("spring.application")
public record ApplicationIdentityProperties(@Nullable String name) {
  /** Identidad obligatoria para capacidades que no admiten un nombre implícito. */
  public String requiredName() {
    if (name == null) throw new IllegalStateException("spring.application.name es obligatorio");
    return name;
  }

  /** Default histórico de observabilidad y mensajería, sin sustituir una cadena vacía explícita. */
  public String nameOrApplication() {
    return name == null ? "application" : name;
  }
}
