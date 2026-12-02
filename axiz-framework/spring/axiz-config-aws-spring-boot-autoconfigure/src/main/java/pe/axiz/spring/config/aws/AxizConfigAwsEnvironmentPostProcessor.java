package pe.axiz.spring.config.aws;

import java.util.List;
import java.util.Map;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import pe.axiz.spring.config.AxizConfigEnvironmentPostProcessor;
import pe.axiz.spring.config.ConfigurationEnvironment;
import pe.axiz.spring.config.ConfigurationImports;
import pe.axiz.spring.config.support.ConfigurationBindingPrivacy;

/**
 * Selecciona Parameter Store antes de los ConfigMaps montados y antes de cualquier acceso remoto.
 */
public final class AxizConfigAwsEnvironmentPostProcessor
    implements EnvironmentPostProcessor, Ordered {
  @Override
  public int getOrder() {
    return AxizConfigEnvironmentPostProcessor.ORDER - 1;
  }

  @Override
  public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication application) {
    verifyWebIdentity(env);
    var selection = new ParameterStoreBootstrapSelection(select(env));
    env.getPropertySources().addLast(selection);
    if (!ConfigurationBindingPrivacy.binder(env)
        .bind("axiz.config.enabled", Boolean.class)
        .orElseGet(() -> true)) return;
    var selected = selection.getSource();
    if (selected.enabled())
      ConfigurationImports.append(
          env,
          "axizParameterStoreImports",
          List.of(
              "optional:aws-parameterstore:"
                  + selected.prefix()
                  + "/"
                  + selected.environment()
                  + "/"
                  + selected.application()
                  + "/"),
          ConfigurationBindingPrivacy.binder(env)
              .bind("spring.config.import", String.class)
              .orElse(null));
    env.getPropertySources()
        .addLast(
            new MapPropertySource(
                "axizConfigAwsDefaults",
                Map.of(
                    "spring.cloud.aws.parameterstore.enabled",
                        "${axiz.config.parameter-store.enabled:false}",
                    "spring.cloud.aws.secretsmanager.enabled", "false")));
  }

  static ParameterStoreBootstrapSelection.Selection select(ConfigurableEnvironment env) {
    Binder binder = ConfigurationBindingPrivacy.binder(env);
    return new ParameterStoreBootstrapSelection.Selection(
        ConfigurationEnvironment.normalize(
            binder.bind("axiz.config.environment", String.class).orElse(null)),
        binder.bind("axiz.config.parameter-store.enabled", Boolean.class).orElseGet(() -> false),
        binder.bind("axiz.config.parameter-store.application", String.class).orElseGet(() -> ""),
        binder.bind("axiz.config.parameter-store.prefix", String.class).orElseGet(() -> "/axiz"));
  }

  private static void verifyWebIdentity(ConfigurableEnvironment env) {
    String role =
        ConfigurationBindingPrivacy.binder(env).bind("aws.role-arn", String.class).orElse(null);
    if (role == null)
      role =
          ConfigurationBindingPrivacy.binder(env).bind("aws-role-arn", String.class).orElse(null);
    String token =
        ConfigurationBindingPrivacy.binder(env)
            .bind("aws.web-identity-token-file", String.class)
            .orElse(null);
    if (token == null)
      token =
          ConfigurationBindingPrivacy.binder(env)
              .bind("aws-web-identity-token-file", String.class)
              .orElse(null);
    if ((role != null || token != null)
        && (role == null || role.isBlank() || token == null || token.isBlank()))
      throw new IllegalStateException(
          "IRSA requires both AWS_ROLE_ARN and AWS_WEB_IDENTITY_TOKEN_FILE");
  }
}
