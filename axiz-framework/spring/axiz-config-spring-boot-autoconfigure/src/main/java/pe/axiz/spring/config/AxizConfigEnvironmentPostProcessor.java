package pe.axiz.spring.config;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.util.StringUtils;
import pe.axiz.core.commons.Environments;
import pe.axiz.spring.config.support.ConfigurationBindingPrivacy;

/**
 * Importa los ConfigMaps montados antes de Config Data, después de las convenciones del proveedor;
 * sin API de Kubernetes.
 */
public class AxizConfigEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

  /**
   * Se ejecuta después de la guardia JVM (+6) y antes del procesamiento de config data de Boot
   * ({@code HIGHEST_PRECEDENCE + 10}).
   */
  public static final int ORDER = Ordered.HIGHEST_PRECEDENCE + 7;

  /** Ubicación donde el chart monta los ConfigMaps. */
  public static final String DEFAULT_DIRECTORY = "/etc/axiz/config";

  static final String IMPORTS = "axizConfigImports";

  @Override
  public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication application) {
    var selection =
        new ConfigBootstrapSelection(
            new ConfigBootstrapSelection.Selection(
                ConfigurationEnvironment.normalize(
                    ConfigurationBindingPrivacy.binder(env)
                        .bind("axiz.config.environment", String.class)
                        .orElse(null))));
    env.getPropertySources().addLast(selection);
    if (!Boolean.TRUE.equals(
        ConfigurationBindingPrivacy.binder(env)
            .bind("axiz.config.enabled", Boolean.class)
            .orElseGet(() -> true))) {
      return;
    }
    boolean cluster =
        inCluster(env) && !Environments.allowsInMemoryState(selection.getSource().environment());
    if (cluster) ConfigurationEnvironment.requireEnvironment(selection.getSource().environment());
    List<String> imports = new ArrayList<>();

    if (cluster) {
      String dir =
          Objects.requireNonNullElse(
              ConfigurationBindingPrivacy.binder(env)
                  .bind("axiz.config.directory", String.class)
                  .orElse(null),
              DEFAULT_DIRECTORY);
      String base = dir.endsWith("/") ? dir.substring(0, dir.length() - 1) : dir;
      imports.add("optional:file:" + base + "/common/application.yaml");
      imports.add("file:" + base + "/service/application.yaml");
      imports.add("file:" + base + "/errors/application.yaml");
    }
    ConfigurationImports.append(
        env,
        IMPORTS,
        imports,
        ConfigurationBindingPrivacy.binder(env)
            .bind("spring.config.import", String.class)
            .orElse(null));
  }

  static boolean inCluster(ConfigurableEnvironment env) {
    String platform =
        ConfigurationBindingPrivacy.binder(env)
            .bind("spring.main.cloud-platform", String.class)
            .orElse(null);
    if (platform != null) {
      return "kubernetes".equalsIgnoreCase(platform);
    }
    return StringUtils.hasText(
            ConfigurationBindingPrivacy.binder(env)
                .bind("kubernetes-service-host", String.class)
                .orElse(null))
        && StringUtils.hasText(
            ConfigurationBindingPrivacy.binder(env)
                .bind("kubernetes-service-port", String.class)
                .orElse(null));
  }

  @Override
  public int getOrder() {
    return ORDER;
  }
}
