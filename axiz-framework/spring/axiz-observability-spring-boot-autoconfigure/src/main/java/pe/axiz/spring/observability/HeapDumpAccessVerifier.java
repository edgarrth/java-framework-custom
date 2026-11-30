package pe.axiz.spring.observability;

import org.apache.commons.logging.Log;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.logging.DeferredLogFactory;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import pe.axiz.core.commons.Environments;
import pe.axiz.spring.config.support.ConfigurationBindingPrivacy;
import pe.axiz.spring.config.support.DeploymentEnvironmentPolicy;

/** Impide reabrir heapdump en entornos desplegados, incluso sin exposición HTTP. */
public final class HeapDumpAccessVerifier implements EnvironmentPostProcessor, Ordered {
  private final Log logger;

  public HeapDumpAccessVerifier(DeferredLogFactory logs) {
    this.logger = logs.getLog(getClass());
  }

  @Override
  public int getOrder() {
    return Ordered.LOWEST_PRECEDENCE;
  }

  @Override
  public void postProcessEnvironment(
      ConfigurableEnvironment environment, SpringApplication application) {
    if (!validate(environment))
      logger.warn("Verificación de acceso heapdump omitida por selector explícito local/test/ci");
  }

  // Se repite después de registrar las definiciones para incluir @PropertySource del consumidor.
  static boolean validate(ConfigurableEnvironment environment) {
    Binder binder = ConfigurationBindingPrivacy.binder(environment);
    String selected = binder.bind("axiz.config.environment", String.class).orElse(null);
    DeploymentEnvironmentPolicy.verify(System.getenv("AXIZ_CONFIG_ENVIRONMENT"), selected);
    if (Environments.allowsInMemoryState(selected)) return false;
    Access maximum =
        binder
            .bind("management.endpoints.access.max-permitted", Access.class)
            .orElse(Access.UNRESTRICTED);
    Access requested =
        binder
            .bind("management.endpoint.heapdump.access", Access.class)
            .orElseGet(
                () ->
                    binder
                        .bind("management.endpoints.access.default", Access.class)
                        .orElse(Access.NONE));
    if (maximum != Access.NONE && requested != Access.NONE)
      throw new IllegalStateException(
          "management.endpoint.heapdump.access debe resolver a none fuera de local/test/ci");
    return true;
  }

  // Mismos valores de Boot; no obliga a cargar Actuator cuando solo se usa observabilidad.
  private enum Access {
    NONE,
    READ_ONLY,
    UNRESTRICTED
  }
}
