package pe.axiz.spring.config.support;

import java.util.Locale;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import pe.axiz.core.commons.Environments;

/** Impide que otra fuente cambie el selector declarado por un despliegue. No lee el proceso. */
public final class DeploymentEnvironmentPolicy {
  private DeploymentEnvironmentPolicy() {}

  public static void verify(@Nullable String declared, @Nullable String resolved) {
    if (declared != null
        && !Environments.allowsInMemoryState(declared)
        && !Objects.equals(normalize(declared), normalize(resolved)))
      throw new IllegalStateException(
          "AXIZ_CONFIG_ENVIRONMENT no puede ser sobrescrito por otra fuente de configuración");
  }

  private static @Nullable String normalize(@Nullable String value) {
    return value == null ? null : value.strip().toLowerCase(Locale.ROOT);
  }
}
